import { Enter, ICON_EDITAR, ICON_ELIMINAR, dataRequiredClear, formatearImportes, importeFormato, validarCampos, formatearCantidades, configurarCantidad, quitarFormatoCantidad } from "../../../js/utilidades.js";
import { showSuccessToast, showWarningToast } from "../../../js/toast.js";
import { crearPedido, actualizarPedido, getByIdPedido, listClientes, listDeposito, listEmpresa, precioVentaProducto } from "../../../js/apiEndpoints.js";
import { postData, putData, getData, SearchRuc } from "../../../js/apiService.js";
import { cleanupLoader, hideLoader, showLoader } from "../../../js/loader.js";
import ModalCliente from "../../componente/ModalCliente.js";
import ModalProducto from "../../componente/ModalProducto.js";

const $ = (id) => document.getElementById(id);

let detalle = [];
let editIndex = null;
let selectedProductoActual = null;
let selectedClienteActual = null;
let precioRequestSequence = 0;
let depositoForzado = null;      // depósito forzado por la empresa (oculta el select)
let pedidoId = 0;
let estado = "PENDIENTE";
let editable = true;

const modalCliente = new ModalCliente({ onSelect: (cliente) => aplicarClienteSeleccionado(cliente) });
const modalProducto = new ModalProducto({ onSelect: (producto) => aplicarProductoSeleccionado(producto) });

Enter();
cleanupLoader();

function hoy() {
    const f = new Date();
    return `${f.getFullYear()}-${String(f.getMonth() + 1).padStart(2, "0")}-${String(f.getDate()).padStart(2, "0")}`;
}
function monedaActual() { return $("pedmoneda").value || "PYG"; }
function redondear2(v) { return Math.round((Number(v || 0) + Number.EPSILON) * 100) / 100; }
function normalizarRucTexto(v) { return String(v || "").replace(/\D/g, ""); }

function mapClienteVenta(item) {
    return { id: item.cliid, ruc: item.cliruc || "", nombre: item.clinom || "", tipoPrecio: item.tipoprecio ?? null, raw: item };
}
function getTipoPrecio() {
    const tp = Number(selectedClienteActual?.tipoPrecio ?? 0);
    return Number.isFinite(tp) && tp > 0 ? tp : 0;
}

/* ------- cliente ------- */
function aplicarClienteSeleccionado(cliente) {
    if (!cliente) return;
    selectedClienteActual = {
        id: cliente.id, ruc: cliente.ruc || "", nombre: cliente.nombre || "",
        tipoPrecio: Number(cliente.tipoPrecio || 0) || null, raw: cliente.raw || null
    };
    $("pedcliruc").value = selectedClienteActual.ruc === "0" ? "" : selectedClienteActual.ruc;
    $("pedclinombre").value = selectedClienteActual.nombre;
    if (selectedProductoActual?.id) void actualizarPrecioProductoSeleccionado();
    $("pedcondicion").focus();
}
function limpiarClienteSeleccionado({ keepRuc = false } = {}) {
    selectedClienteActual = null;
    if (!keepRuc) $("pedcliruc").value = "";
    $("pedclinombre").value = "";
}
function openClienteBusquedaModal() {
    modalCliente.abrir({ query: "", onSelect: (cliente) => aplicarClienteSeleccionado(cliente) });
}
function handleClienteRucInput() {
    if (!selectedClienteActual) return;
    if ($("pedcliruc").value.trim() !== String(selectedClienteActual.ruc || "").trim()) {
        limpiarClienteSeleccionado({ keepRuc: true });
    }
}
async function buscarClientePorRuc() {
    const valor = $("pedcliruc").value.trim();
    if (normalizarRucTexto(valor).length <= 3) return false;
    try {
        const cliente = await SearchRuc(valor);
        const c = cliente?.data?.[0];
        if (c) {
            $("pedcliruc").value = `${c.ruc}-${c.dv}`;
            if (!selectedClienteActual?.id) $("pedclinombre").value = c.nombre || "";
        }
    } catch (e) { console.error("RUC:", e); }
    try {
        const response = await postData(listClientes, { texto: valor, limit: 20, offset: 0 }, "Cliente");
        if (!response.success) return false;
        const match = (response.objectsList || []).find((it) => normalizarRucTexto(it.cliruc) === normalizarRucTexto($("pedcliruc").value));
        if (match) { aplicarClienteSeleccionado(mapClienteVenta(match)); return true; }
    } catch (e) { console.error("Cliente RUC:", e); }
    return false;
}
async function buscarClientePorRucYContinuar() {
    if (normalizarRucTexto($("pedcliruc").value.trim()).length <= 3) {
        $("pedcliruc").focus(); $("pedcliruc").select(); return;
    }
    await buscarClientePorRuc();
    $("pedcondicion").focus();
}
function handleClienteRucEnter(event) {
    if (event.key !== "Enter") return;
    event.preventDefault();
    event.stopPropagation();
    if (!$("pedcliruc").value.trim()) { openClienteBusquedaModal(); return; }
    void buscarClientePorRucYContinuar();
}

/* ------- producto + precio ------- */
function habilitarPrecio(h) { $("precio").disabled = !h; $("btnAgregarItem").disabled = !h; }
function construirTextoPrecio(item) { return importeFormato(Number(item.precio || 0), item.moneda || monedaActual()); }
function aplicarPrecioSeleccionado(idx = 0) {
    if (!selectedProductoActual) return;
    const op = (selectedProductoActual.precioOpciones || [])[idx];
    if (!op) { selectedProductoActual.precio = null; selectedProductoActual.iva = 0; $("precio").value = ""; return; }
    selectedProductoActual.precio = Number(op.precio || 0);
    selectedProductoActual.iva = Number(op.iva || 0);
    $("precio").value = String(idx);
}
function renderPrecioOptions(items = []) {
    const sel = $("precio");
    if (!items.length) { sel.innerHTML = '<option value="">Seleccionar...</option>'; return; }
    sel.innerHTML = items.map((item, i) => `<option value="${i}">${construirTextoPrecio(item)}</option>`).join("");
    aplicarPrecioSeleccionado(0);
}
async function actualizarPrecioProductoSeleccionado() {
    if (!selectedProductoActual?.id) return;
    const requestId = ++precioRequestSequence;
    const moneda = monedaActual();
    habilitarPrecio(false);
    $("precio").innerHTML = '<option value="">Consultando precios...</option>';
    try {
        const response = await postData(precioVentaProducto, { productoId: Number(selectedProductoActual.id), tipoPrecio: getTipoPrecio(), moneda }, "Precio de venta");
        if (requestId !== precioRequestSequence) return;
        const precios = response.objectsList || [];
        if (!precios.length) throw new Error("Sin precio.");
        selectedProductoActual.precioOpciones = precios.map((it) => ({
            tipoPrecio: Number(it.tipoPrecio || 0), moneda: it.moneda || moneda, precio: Number(it.precio || 0), iva: Number(it.iva || 0)
        }));
        renderPrecioOptions(selectedProductoActual.precioOpciones);
    } catch (e) {
        if (requestId !== precioRequestSequence) return;
        selectedProductoActual.precio = null; selectedProductoActual.precioOpciones = [];
        $("precio").innerHTML = '<option value="">Sin precio disponible</option>';
        console.error("Precio:", e);
    } finally {
        if (requestId === precioRequestSequence) habilitarPrecio(true);
    }
}
async function aplicarProductoSeleccionado(producto) {
    if (!producto) return;
    selectedProductoActual = { id: producto.id, descripcion: producto.descripcion || "", gtin: producto.gtin || "", precio: null, precioOpciones: [], iva: 10 };
    $("codigo").value = String(selectedProductoActual.id ?? "");
    $("producto").value = selectedProductoActual.descripcion;
    configurarCantidad($("cantidad"), producto.decimales ?? 3);
    await actualizarPrecioProductoSeleccionado();
    $("cantidad").focus();
}
function openProductoBusquedaModal() {
    modalProducto.abrir({ query: "", idDeposito: depositoPedidoActual() || 1, onSelect: (p) => aplicarProductoSeleccionado(p) });
}
function limpiarProductoSeleccionado({ keepCodigo = false } = {}) {
    selectedProductoActual = null;
    if (!keepCodigo) $("codigo").value = "";
    $("producto").value = "";
    $("precio").innerHTML = '<option value="">Seleccionar...</option>';
    habilitarPrecio(true);
}
function handleCodigoInput() {
    if (!selectedProductoActual) return;
    if ($("codigo").value.trim() !== String(selectedProductoActual.id ?? "").trim()) limpiarProductoSeleccionado({ keepCodigo: true });
}
function handleCodigoEnter(event) {
    if (event.key !== "Enter") return;
    event.preventDefault(); event.stopPropagation();
    openProductoBusquedaModal();
}

/* ------- detalle ------- */
function calcularItem(item) {
    const subtotal = item.cantidad * item.precio;
    const iva = item.iva === 10 ? subtotal / 11 : item.iva === 5 ? subtotal / 21 : 0;
    return { subtotal, iva };
}
function calcularTotales() {
    return detalle.reduce((acc, item) => {
        const c = calcularItem(item);
        acc.total += c.subtotal;
        if (item.iva === 10) acc.iva10 += c.iva;
        if (item.iva === 5) acc.iva5 += c.iva;
        return acc;
    }, { iva5: 0, iva10: 0, total: 0 });
}
function actualizarTotales() {
    const t = calcularTotales();
    $("iva5").textContent = importeFormato(t.iva5, monedaActual());
    $("iva10").textContent = importeFormato(t.iva10, monedaActual());
    $("totalPedido").textContent = importeFormato(t.total, monedaActual());
}
function renderDetalle() {
    const body = $("detalleBody");
    body.innerHTML = "";
    if (detalle.length === 0) {
        body.innerHTML = `<tr class="sm"><td colspan="6"><div class="empty-detail"><div><i class="fa-solid fa-clipboard-list"></i><p>Agregá productos para cargar el pedido</p></div></div></td></tr>`;
        actualizarTotales();
        return;
    }
    detalle.forEach((item, index) => {
        const c = calcularItem(item);
        const fila = document.createElement("tr");
        fila.classList.add("sm");
        fila.innerHTML = `
            <td data-label="Producto">${item.descripcion}</td>
            <td data-label="Cantidad" class="text-right">${item.cantidad}</td>
            <td data-label="Precio" class="text-right">${importeFormato(item.precio, monedaActual())}</td>
            <td data-label="IVA" class="text-right">${item.iva}%</td>
            <td data-label="Subtotal" class="text-right">${importeFormato(c.subtotal, monedaActual())}</td>
            <td data-label="Acciones">${editable ? `<div class="action-buttons">
                <button class="btn-icon" tipo-btn="editarItem" data-index="${index}" title="Editar">${ICON_EDITAR}</button>
                <button class="btn-icon" tipo-btn="eliminarItem" data-index="${index}" title="Eliminar">${ICON_ELIMINAR}</button>
            </div>` : ""}</td>`;
        body.appendChild(fila);
    });
    document.querySelectorAll('[tipo-btn="editarItem"]').forEach((b) => b.addEventListener("click", () => editarItem(Number(b.dataset.index))));
    document.querySelectorAll('[tipo-btn="eliminarItem"]').forEach((b) => b.addEventListener("click", () => eliminarItem(Number(b.dataset.index))));
    actualizarTotales();
}
function agregarItem() {
    if (!editable) return;
    if (!$("cantidad").value.trim()) $("cantidad").value = "1";
    if (!validarCampos($("detalleForm"))) return;
    const producto = selectedProductoActual;
    const cantidad = quitarFormatoCantidad($("cantidad").value) || 0;
    const precio = Number(selectedProductoActual?.precio || 0);
    if (!producto || cantidad <= 0 || !precio) { showWarningToast("Atención", "Verificá producto, cantidad y precio.", 2500); return; }
    const item = { productoId: producto.id, codigo: String(producto.id ?? ""), gtin: producto.gtin || "", descripcion: producto.descripcion, cantidad, precio, iva: Number(producto.iva || 10) };
    if (editIndex !== null) detalle[editIndex] = item; else detalle.push(item);
    renderDetalle();
    limpiarDetalleForm();
    $("codigo").focus();
}
function editarItem(index) {
    if (!editable) return;
    const item = detalle[index];
    if (!item) return;
    editIndex = index;
    selectedProductoActual = { id: item.productoId, descripcion: item.descripcion, gtin: item.gtin, precio: item.precio, iva: item.iva, precioOpciones: [{ tipoPrecio: 0, moneda: monedaActual(), precio: item.precio, iva: item.iva }] };
    $("codigo").value = String(item.productoId);
    $("producto").value = item.descripcion;
    $("cantidad").value = String(item.cantidad);
    renderPrecioOptions(selectedProductoActual.precioOpciones);
    $("btnAgregarItem").innerHTML = '<i class="fa-regular fa-pen-to-square"></i> Modificar';
    $("cantidad").focus();
}
function eliminarItem(index) {
    if (!editable) return;
    if (editIndex === index) limpiarDetalleForm();
    detalle.splice(index, 1);
    renderDetalle();
}
function limpiarDetalleForm() {
    $("detalleForm").reset();
    editIndex = null;
    limpiarProductoSeleccionado();
    $("btnAgregarItem").innerHTML = '<i class="fa-solid fa-plus"></i> Agregar';
    dataRequiredClear();
}

/* ------- depósito (igual que Facturación Venta) ------- */
async function cargarDepositoPedido() {
    const [empresaResp, depsResp] = await Promise.all([
        postData(listEmpresa, { texto: "", limit: 1, offset: 0 }, "Empresa"),
        postData(listDeposito, { texto: "", limit: 0, offset: 0 }, "Depósito")
    ]);
    const empresa = empresaResp.success ? (empresaResp.objectsList?.[0] || null) : null;
    const deps = depsResp.success ? (depsResp.objectsList || []) : [];
    depositoForzado = (empresa?.usar_deposito_default_venta && empresa?.deposito_default_id) ? Number(empresa.deposito_default_id) : null;
    const wrap = $("depositoPedidoWrap");
    const select = $("depositoPedido");
    select.innerHTML = deps.map((d) => `<option value="${d.depid}">${d.depnom}</option>`).join("");
    if (depositoForzado) { wrap.hidden = true; }
    else { wrap.hidden = false; if (select.options.length > 0) select.selectedIndex = 0; }
}
function depositoPedidoActual() {
    if (depositoForzado) return depositoForzado;
    const v = Number($("depositoPedido").value || 0);
    return v > 0 ? v : null;
}

/* ------- guardar ------- */
function construirDetallePedido() {
    return detalle.map((item, index) => {
        const tasa = Number(item.iva || 0);
        return {
            pdorden: index + 1,
            pdproid: Number(item.productoId || 0),
            pdcodigo: item.gtin || item.codigo || String(item.productoId || ""),
            pddescri: item.descripcion || "",
            pdcantidad: Number(item.cantidad || 0),
            pdprecio: Number(item.precio || 0),
            pdafectiva: (tasa === 5 || tasa === 10) ? 1 : 3,
            pdtasaiva: tasa,
            pdpropiva: (tasa === 5 || tasa === 10) ? 100 : 0
        };
    });
}
function body() {
    return {
        pedid: pedidoId,
        pedfecha: $("pedfecha").value || null,
        pedcliid: selectedClienteActual?.id || 0,
        pedlirazon: $("pedclinombre").value.trim() || null,
        pedliruc: $("pedcliruc").value.trim() || null,
        pedlidirec: selectedClienteActual?.raw?.clidir || "",
        pedcondvta: $("pedcondicion").value === "CREDITO" ? "R" : "C",
        pedmoneda: monedaActual(),
        pedtipcambio: 1,
        peddepid: depositoPedidoActual(),
        pedobserva: null,
        detalle: construirDetallePedido()
    };
}
async function guardar() {
    if (!editable) return;
    if (!validarCampos($("pedForm"))) return;
    if (!$("pedclinombre").value.trim()) { showWarningToast("Cliente", "Elegí un cliente.", 2500); return; }
    if (detalle.length === 0) { showWarningToast("Sin ítems", "Agregá al menos un producto.", 3000); return; }
    showLoader();
    try {
        const r = pedidoId ? await putData(actualizarPedido, body(), "Pedido") : await postData(crearPedido, body(), "Pedido");
        if (r.success) { showSuccessToast("Guardado", "Pedido guardado", 2000); volver(); }
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}
function volver() { window.location.href = "./listapedidos.html"; }

/* ------- carga ------- */
function setEditable(ed) {
    editable = ed;
    ["pedfecha", "pedcliruc", "pedcondicion", "pedmoneda", "depositoPedido"].forEach((id) => {
        const el = $(id);
        if (el.tagName === "SELECT") { el.style.pointerEvents = ed ? "" : "none"; el.tabIndex = ed ? 0 : -1; }
        else el.readOnly = !ed;
    });
    $("detalleForm").style.display = ed ? "" : "none";
    $("btnGuardar").style.display = ed ? "" : "none";
}
async function cargar(id) {
    const r = await getData(`${getByIdPedido}?id=${id}`, "Pedido");
    if (!r.success) { showWarningToast("No encontrado", "El pedido no existe.", 3000); return; }
    const p = r.data;
    pedidoId = p.pedid; estado = p.pedestado;
    $("pedTitle").textContent = `Pedido Nº ${p.pednumero}/${p.pedejercicio}`;
    $("pedfecha").value = p.pedfecha || "";
    $("pedcliruc").value = p.pedliruc || "";
    $("pedclinombre").value = p.pedlirazon || "";
    selectedClienteActual = { id: p.pedcliid, ruc: p.pedliruc || "", nombre: p.pedlirazon || "", tipoPrecio: null, raw: { clidir: p.pedlidirec || "" } };
    $("pedcondicion").value = p.pedcondvta === "R" ? "CREDITO" : "CONTADO";
    $("pedmoneda").value = p.pedmoneda || "PYG";
    if (p.peddepid && !depositoForzado) $("depositoPedido").value = String(p.peddepid);
    detalle = (p.detalle || []).map((d) => ({
        productoId: d.pdproid, codigo: String(d.pdproid ?? ""), gtin: d.pdcodigo || "", descripcion: d.pddescri,
        cantidad: Number(d.pdcantidad), precio: Number(d.pdprecio), iva: Number(d.pdtasaiva)
    }));
    setEditable(estado === "PENDIENTE");
    renderDetalle();
}

/* ------- init ------- */
async function init() {
    $("pedcliruc").addEventListener("input", handleClienteRucInput);
    $("pedcliruc").addEventListener("keydown", handleClienteRucEnter, true);
    $("pedcliruc").addEventListener("blur", () => { void buscarClientePorRuc(); });
    $("pedclinombre").addEventListener("click", () => { if (editable) openClienteBusquedaModal(); });

    $("codigo").addEventListener("input", handleCodigoInput);
    $("codigo").addEventListener("keydown", handleCodigoEnter, true);
    $("producto").addEventListener("click", () => { if (editable) openProductoBusquedaModal(); });

    $("pedmoneda").addEventListener("change", async () => {
        formatearImportes(monedaActual());
        renderDetalle();
        if (selectedProductoActual?.id) await actualizarPrecioProductoSeleccionado();
    });

    // Enter sobre el botón Agregar lo activa (captura antes del Enter global).
    $("detalleForm").addEventListener("keydown", (e) => {
        if (e.key === "Enter" && e.target && e.target.id === "btnAgregarItem") {
            e.preventDefault(); e.stopPropagation(); agregarItem();
        }
    }, true);

    $("btnAgregarItem").addEventListener("click", agregarItem);
    $("btnCancel").addEventListener("click", volver);
    $("btnGuardar").addEventListener("click", () => void guardar());

    showLoader();
    try {
        await cargarDepositoPedido();
        const idURL = Number(new URLSearchParams(window.location.search).get("id") || 0);
        if (idURL) await cargar(idURL);
        else { $("pedfecha").value = hoy(); setEditable(true); }
        formatearImportes(monedaActual());
        formatearCantidades();
        renderDetalle();
        Enter();
        if (editable) $("pedfecha").focus();
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}

void init();
