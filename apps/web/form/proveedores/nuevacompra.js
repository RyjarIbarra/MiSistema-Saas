import {
    getByIdCompra, crearCompra, actualizarCompra, confirmarCompra,
    listDeposito, getByIdProducto, listEmpresa, listUnidad, buscarPorRucProveedor
} from "../../js/apiEndpoints.js";
import { cargaOptionsMoneda } from "../../js/options.js";
import { getData, postData, putData, SearchRuc } from "../../js/apiService.js";
import { cleanupLoader, hideLoader, showLoader } from "../../js/loader.js";
import { showSuccessToast, showWarningToast } from "../../js/toast.js";
import { Enter, validarCampos, importeFormato, formatearImportes, limpiarImportes, quitarFormato, formatearCantidades, configurarCantidad, quitarFormatoCantidad, cantidadFormato, ICON_ELIMINAR, ICON_EDITAR, configurarInputs } from "../../js/utilidades.js";
import ModalProveedor from "../componente/ModalProveedor.js";
import ModalProducto from "../componente/ModalProducto.js";
import DetallePago from "../componente/DetallePago.js";
import DetalleCredito from "../componente/DetalleCredito.js";

const detallePago = new DetallePago();
const detalleCredito = new DetalleCredito();

const $ = (id) => document.getElementById(id);
const COMBO = { texto: "", limit: 1000, offset: 0 };
const hoy = () => new Date().toISOString().slice(0, 10);
const num = (v) => { const n = parseFloat(String(v ?? "").replace(",", ".")); return isNaN(n) ? 0 : n; };
// Autocompletado con ceros a la izquierda al perder foco (mismo patrón que Configuración → Timbrados).
// El filtro de solo-dígitos lo aporta configurarInputs() sobre los inputs con data-tipo="numero".
const pad = (v, n) => { const d = String(v ?? "").replace(/\D/g, ""); return d ? d.padStart(n, "0") : ""; };
const padBlur = (id, n) => $(id).addEventListener("blur", (e) => { e.target.value = pad(e.target.value, n); });

// Nº de factura en un solo campo con formato EEE-PPP-NNNNNNN (estab-punto-nro).
// Con guiones respeta cada bloque; sin guiones y con largo suficiente (>=7) lo separa por
// posición (3 + 3 + resto), así "001001001256" se interpreta como estab 001, punto 001, nro 001256.
function partesNroFactura(v) {
    const s = String(v ?? "");
    if (s.includes("-")) {
        const p = s.split("-").map((x) => x.replace(/\D/g, ""));
        return { estab: p[0] || "", punto: p[1] || "", nro: p[2] || "" };
    }
    const d = s.replace(/\D/g, "");
    if (!d) return { estab: "", punto: "", nro: "" };
    if (d.length >= 7) return { estab: d.slice(0, 3), punto: d.slice(3, 6), nro: d.slice(6) };
    return { estab: "", punto: "", nro: d };   // muy corto: no se puede separar, queda a completar
}
function formatearNroFactura(v) {
    const { estab, punto, nro } = partesNroFactura(v);
    if (!estab && !punto && !nro) return "";
    if (!estab && !punto) return nro;   // incompleto: se deja tal cual para que el usuario complete
    return `${pad(estab, 3)}-${pad(punto, 3)}-${pad(nro, 7)}`;
}

let compraId = 0, estado = "BORRADOR", monedaActual = "PYG", monedaDefault = "PYG", editable = true;
let selProveedor = null;    // {id, ruc, nombre}
let ultimoRucBuscado = "";  // evita disparar la búsqueda dos veces (Enter + change)
let selProducto = null;     // {proid, descri, afe, tasa, prop}
let items = [];             // {proid, descri, cantidad, costo, afe, tasa, prop}
let editIndex = null;       // índice del ítem en edición (como Facturación Venta)
const cacheProd = new Map();
const unidadesDec = {};     // código de unidad -> decimales que admite (0 = enteros)

Enter();
cleanupLoader();

const fmt = (v) => importeFormato(v || 0, monedaActual);
const IVA_LABEL = (afe, tasa) => (afe === 2 || afe === 3) ? "Exenta" : `${tasa}%`;

/* ------- componentes de búsqueda ------- */
const modalProveedor = new ModalProveedor({ onSelect: (p) => aplicarProveedor(p) });
const modalProducto = new ModalProducto({ onSelect: (p) => aplicarProducto(p) });

function aplicarProveedor(p) {
    if (!p) return;
    selProveedor = { id: p.id, ruc: p.ruc || "", nombre: p.nombre || "" };
    $("compprvruc").value = p.ruc === "0" ? "" : (p.ruc || "");
    $("compprvrazon").value = p.nombre || "";
    $("compcondicion").focus();
}
function abrirModalProveedor() {
    if (!editable) return;
    modalProveedor.abrir({ query: $("compprvruc").value.trim(), onSelect: (p) => aplicarProveedor(p) });
}

// Autocompleta la razón social por RUC: primero busca en la base del tenant (con o sin DV);
// si no existe, consulta el padrón de RUC del administrador (FacturAdmin).
async function buscarProveedorPorRuc() {
    if (!editable) return;
    const ruc = $("compprvruc").value.trim();
    if (!ruc) return;
    if (ruc === ultimoRucBuscado) return;   // ya se buscó este RUC (Enter + change no dispara dos veces)
    ultimoRucBuscado = ruc;
    const base = ruc.split("-")[0];
    if (selProveedor && selProveedor.ruc && selProveedor.ruc.split("-")[0] === base) return;   // ya resuelto
    try {
        // 1) Base del tenant (ignora el dígito verificador).
        const r = await getData(`${buscarPorRucProveedor}?ruc=${encodeURIComponent(ruc)}`, "Proveedor");
        const p = r && r.data && r.data.prvid ? r.data : null;
        if (p) {
            selProveedor = { id: p.prvid, ruc: p.prvruc || ruc, nombre: p.prvrazon || "" };
            $("compprvruc").value = selProveedor.ruc;
            $("compprvrazon").value = selProveedor.nombre;
            return;
        }
        // 2) No está en el tenant → consultar el padrón de RUC (la lista viene en `data`).
        const padron = await SearchRuc(ruc);
        const c = padron?.data?.[0] || null;
        if (c) {
            selProveedor = null;   // no registrado en el tenant (todavía sin id)
            $("compprvruc").value = c.dv != null ? `${c.ruc}-${c.dv}` : c.ruc;
            $("compprvrazon").value = c.nombre || "";
        } else {
            selProveedor = null;
            $("compprvrazon").value = "";
        }
    } catch (e) {
        console.error(e);
    }
}

async function aplicarProducto(p) {
    if (!p) return;
    let iva = cacheProd.get(p.id);
    if (!iva) {
        try {
            const r = await getData(`${getByIdProducto}?id=${p.id}`, "Producto");
            const d = r?.data || {};
            iva = { afe: d.afectacion_iva ?? 1, tasa: d.tasa_iva ?? 10, prop: Number(d.proporcion_iva ?? 100), descri: d.prodesc || p.descripcion, unidad: d.unidad };
            cacheProd.set(p.id, iva);
        } catch { iva = { afe: 1, tasa: 10, prop: 100, descri: p.descripcion, unidad: null }; }
    }
    selProducto = { proid: p.id, descri: iva.descri || p.descripcion, afe: iva.afe, tasa: iva.tasa, prop: iva.prop };
    // Ajusta la cantidad según la unidad del producto (0 decimales = enteros, bloquea la coma).
    const dec = (iva.unidad != null && unidadesDec[iva.unidad] != null) ? unidadesDec[iva.unidad] : 3;
    configurarCantidad($("cantidad"), dec);
    $("codigo").value = String(p.id);
    $("producto").value = selProducto.descri;
    $("cantidad").focus();
}
function abrirModalProducto() {
    if (!editable) return;
    const depid = Number($("compdepid").value || 0);
    if (!depid) { showWarningToast("Depósito", "Elegí primero el depósito de la cabecera.", 2500); return; }
    modalProducto.abrir({ query: "", idDeposito: depid, onSelect: (p) => aplicarProducto(p) });
}

/* ------- combos ------- */
async function cargarCombos() {
    const [opcionesMoneda, rd, re, ru] = await Promise.all([
        cargaOptionsMoneda(),
        postData(listDeposito, COMBO, "Depósito"),
        postData(listEmpresa, { texto: "", limit: 1, offset: 0 }, "Empresa"),
        postData(listUnidad, COMBO, "Unidad")
    ]);
    (ru.objectsList || []).forEach((u) => { unidadesDec[u.codigo] = Number(u.um_decimales ?? 3); });
    // El select siempre lleva la lista completa de monedas (servicio de opciones / tabla moneda).
    $("compmoneda").innerHTML = opcionesMoneda;
    // Si la empresa tiene una moneda por defecto configurada, la dejamos seleccionada.
    monedaDefault = re.objectsList?.[0]?.moneda_default || "";
    if (monedaDefault) $("compmoneda").value = monedaDefault;
    monedaActual = $("compmoneda").value || "PYG";

    // Depósito: solo la lista de depósitos, sin opción vacía. Queda seleccionado el primero.
    const deps = rd.objectsList || [];
    $("compdepid").innerHTML = deps.map((d) => `<option value="${d.depid}">${d.depnom}</option>`).join("");
}

/* ------- ítems ------- */
function agregarItem() {
    if (!editable) return;
    if (!selProducto) { showWarningToast("Producto", "Buscá y elegí un producto (campo Código).", 2500); return; }
    const cantidad = quitarFormatoCantidad($("cantidad").value) || 0;
    const costo = quitarFormato($("costo").value, monedaActual) || 0;
    if (cantidad <= 0) { showWarningToast("Cantidad", "La cantidad debe ser mayor a cero.", 2500); return; }
    if (costo <= 0) { showWarningToast("Costo", "El costo debe ser mayor a cero.", 2500); return; }
    const item = { ...selProducto, cantidad, costo };
    if (editIndex !== null) items[editIndex] = item; else items.push(item);
    limpiarEntrada();
    render();
}

function limpiarEntrada() {
    selProducto = null; editIndex = null;
    $("codigo").value = ""; $("producto").value = ""; $("cantidad").value = ""; $("costo").value = "";
    $("btnAgregarItem").innerHTML = '<i class="fa-solid fa-plus"></i> Agregar';
    $("codigo").focus();
}

function editarItem(idx) {
    const it = items[idx];
    if (!it) return;
    selProducto = { proid: it.proid, descri: it.descri, afe: it.afe, tasa: it.tasa, prop: it.prop };
    editIndex = idx;
    $("codigo").value = String(it.proid); $("producto").value = it.descri;
    $("cantidad").value = cantidadFormato(it.cantidad); $("costo").value = importeFormato(it.costo, monedaActual);
    $("btnAgregarItem").innerHTML = '<i class="fa-regular fa-pen-to-square"></i> Modificar';
    $("cantidad").focus();
}

function cancelarEdicion() { limpiarEntrada(); }

function render() {
    const tb = $("detalleBody");
    if (items.length === 0) {
        tb.innerHTML = `<tr class="sm"><td colspan="6"><div class="empty-detail"><div><i class="fa-solid fa-cart-flatbed"></i><p>Agregá productos para cargar la compra</p></div></div></td></tr>`;
    } else {
        tb.innerHTML = items.map((it, idx) => {
            const sub = it.cantidad * it.costo;
            return `<tr class="sm">
                <td>${it.descri}</td>
                <td class="text-right">${it.cantidad}</td>
                <td class="text-right">${fmt(it.costo)}</td>
                <td class="text-right">${IVA_LABEL(it.afe, it.tasa)}</td>
                <td class="text-right" style="font-weight:600;">${fmt(sub)}</td>
                <td style="text-align:center;">${editable ? `<button class="btn-icon" data-edit="${idx}" title="Modificar">${ICON_EDITAR}</button><button class="btn-icon" data-del="${idx}" title="Quitar">${ICON_ELIMINAR}</button>` : ""}</td>
            </tr>`;
        }).join("");
        tb.querySelectorAll("[data-edit]").forEach((b) => b.addEventListener("click", () => editarItem(Number(b.dataset.edit))));
        tb.querySelectorAll("[data-del]").forEach((b) => b.addEventListener("click", () => { const i = Number(b.dataset.del); if (editIndex === i) cancelarEdicion(); items.splice(i, 1); render(); }));
    }
    recalc();
}

function recalc() {
    let g10 = 0, i10 = 0, g5 = 0, i5 = 0, ex = 0, tot = 0;
    for (const it of items) {
        const sub = it.cantidad * it.costo;
        if (it.afe === 2 || it.afe === 3) ex += sub;
        else {
            const gravConIva = sub * ((it.afe === 4 ? it.prop : 100) / 100);
            const base = gravConIva / (1 + it.tasa / 100);
            const iva = gravConIva - base;
            if (it.afe === 4) ex += sub - gravConIva;
            if (it.tasa === 10) { g10 += base; i10 += iva; }
            else if (it.tasa === 5) { g5 += base; i5 += iva; }
        }
        tot += sub;
    }
    const R = (x) => monedaActual === "PYG" ? Math.round(x) : x;
    $("tGrav10").textContent = fmt(R(g10)); $("tIva10").textContent = fmt(R(i10));
    $("tGrav5").textContent = fmt(R(g5)); $("tIva5").textContent = fmt(R(i5));
    $("tExenta").textContent = fmt(R(ex)); $("tTotal").textContent = fmt(R(tot));
}

/* ------- carga ------- */
// En guaraníes el tipo de cambio va bloqueado y en 0; en otra moneda queda editable (si la
// compra está en edición). Usa readOnly para mantener el mismo estilo que el resto de los campos.
function aplicarTipoCambio() {
    const tc = $("comptipcambio");
    const esPyg = monedaActual === "PYG";
    tc.readOnly = !editable || esPyg;
    if (esPyg) tc.value = importeFormato(0, "PYG");   // "0"
}

// Deja un campo en solo-lectura de forma unificada: los inputs usan readOnly; los select y
// checkbox (que ignoran readOnly) se emulan sin interacción pero SIN 'disabled', para que no
// queden grises y se vean igual que el resto de los campos readonly.
function setSoloLectura(el, ro) {
    if (el.tagName === "SELECT" || el.type === "checkbox") {
        el.style.pointerEvents = ro ? "none" : "";
        el.tabIndex = ro ? -1 : 0;
        el.setAttribute("aria-readonly", ro ? "true" : "false");
    } else {
        el.readOnly = ro;
    }
}

function setEditable(ed) {
    editable = ed;
    ["compfecha", "compprvruc", "compcondicion", "compmoneda", "comptipcambio", "compdepid", "comptipdoc", "comptimbrado", "compnrofactura", "compfecvto", "compelectronica"]
        .forEach((id) => setSoloLectura($(id), !ed));
    $("itemForm").style.display = ed ? "" : "none";
    $("btnGuardar").style.display = ed ? "" : "none";
    aplicarTipoCambio();
}

async function cargar(id) {
    const r = await getData(`${getByIdCompra}?id=${id}`, "Compra");
    if (!r.success) { showWarningToast("No encontrada", "La compra no existe.", 3000); return; }
    const c = r.data;
    compraId = c.compraid; estado = c.compestado; monedaActual = c.compmoneda || "PYG";
    $("compTitle").textContent = `Compra Nº ${c.compnumero}/${c.compejercicio}`;
    renderMigas(`Compra Nº ${c.compnumero}/${c.compejercicio}`);
    $("compfecha").value = c.compfecha || ""; $("compprvruc").value = c.compprvruc || ""; $("compprvrazon").value = c.compprvrazon || "";
    selProveedor = { id: c.compprvid, ruc: c.compprvruc || "", nombre: c.compprvrazon || "" };
    $("compcondicion").value = c.compcondicion || "CONTADO"; $("compmoneda").value = c.compmoneda || "";
    $("compcuotas").value = c.compcuotas > 0 ? c.compcuotas : 1;
    $("compentrega").value = importeFormato(c.compentrega ?? 0, c.compmoneda || "PYG");
    toggleCredito();
    $("comptipcambio").value = importeFormato(c.comptipcambio ?? 0, c.compmoneda || "PYG"); $("compdepid").value = String(c.compdepid);
    $("comptimbrado").value = c.comptimbrado || "";
    $("comptipdoc").value = c.comptipdoc || "FAC";
    $("compnrofactura").value = formatearNroFactura(`${c.compestab ?? ""}-${c.comppunexp ?? ""}-${c.compnrocomp ?? ""}`);
    $("compfecvto").value = c.compfecvto || "";
    $("compelectronica").checked = !!c.compelectronica;
    items = (c.detalles || []).map((d) => ({ proid: d.cdproid, descri: d.cddescri, cantidad: Number(d.cdcantidad), costo: Number(d.cdcosto), afe: d.cdafectiva, tasa: d.cdtasaiva, prop: Number(d.cdpropiva ?? 100) }));
    setEditable(estado === "BORRADOR");
    render();
}

// Las cuotas/entrega del crédito ahora se capturan en el modal "Condiciones de Crédito"
// (mismo que Venta a crédito); la fila inline queda oculta y solo guarda los valores para el body.
function toggleCredito() {
    $("filaCredito").style.display = "none";
}

/* ------- guardar (crear + confirmar) ------- */
function body() {
    const nf = partesNroFactura($("compnrofactura").value);
    return {
        compraid: compraId,
        compprvid: selProveedor?.id || 0, compprvruc: $("compprvruc").value.trim() || null, compprvrazon: $("compprvrazon").value.trim() || null,
        compfecha: $("compfecha").value || null, compmoneda: $("compmoneda").value,
        comptipcambio: monedaActual === "PYG" ? 0 : (quitarFormato($("comptipcambio").value, monedaActual) || 1),
        compcondicion: $("compcondicion").value, compdepid: Number($("compdepid").value || 0),
        compcuotas: $("compcondicion").value === "CREDITO" ? Number($("compcuotas").value || 0) : 0,
        compentrega: $("compcondicion").value === "CREDITO" ? (quitarFormato($("compentrega").value, monedaActual) || 0) : 0,
        comptipdoc: $("comptipdoc").value || "FAC", comptimbrado: $("comptimbrado").value.trim() || null,
        compestab: nf.estab ? pad(nf.estab, 3) : null, comppunexp: nf.punto ? pad(nf.punto, 3) : null,
        compnrocomp: nf.nro ? Number(nf.nro) : null,
        compfecvto: $("compfecvto").value || null, compelectronica: $("compelectronica").checked,
        detalles: items.map((it) => ({ cdproid: it.proid, cddescri: it.descri, cddepid: Number($("compdepid").value || 0), cdcantidad: it.cantidad, cdcosto: it.costo, cdafectiva: it.afe, cdtasaiva: it.tasa, cdpropiva: (it.afe === 2 || it.afe === 3) ? 0 : it.prop }))
    };
}
async function guardar() {
    if (!validarCampos($("compForm"))) return;
    if (!$("compprvruc").value.trim() || !$("compprvrazon").value.trim()) { showWarningToast("Proveedor", "Ingresá el RUC y la razón del proveedor.", 2500); return; }
    if (items.length === 0) { showWarningToast("Sin ítems", "Agregá al menos un producto.", 3000); return; }
    // Si la factura NO es electrónica, el vencimiento del timbrado no puede ser anterior a la fecha de la factura.
    const fFactura = $("compfecha").value;
    const fVenc = $("compfecvto").value;
    if (!$("compelectronica").checked && fVenc && fFactura && fVenc < fFactura) {
        showWarningToast("Timbrado", "El timbrado está vencido.", 3500);
        return;
    }
    // Compra a CRÉDITO: abrir el mismo modal que Venta a crédito (cuotas + entrega) antes de registrar.
    if ($("compcondicion").value === "CREDITO") {
        const total = quitarFormato($("tTotal").textContent || "0", monedaActual) || 0;
        detalleCredito.abrir({
            total, moneda: monedaActual,
            entidadLabel: "Proveedor",
            entidadNombre: $("compprvrazon").value.trim(),
            comprobante: $("compnrofactura").value.trim(),
            totalLabel: "Total de la compra",
            cuotas: Number($("compcuotas").value || 1),
            entrega: quitarFormato($("compentrega").value, monedaActual) || 0,
            onConfirmar: ({ cuotas, entrega }) => {
                $("compcuotas").value = cuotas;
                $("compentrega").value = importeFormato(entrega, monedaActual);
                detalleCredito.cerrar();
                void emitirCompra();
            }
        });
        return;
    }
    void emitirCompra();
}

async function emitirCompra() {
    showLoader();
    try {
        const r1 = compraId ? await putData(actualizarCompra, body(), "Compra") : await postData(crearCompra, body(), "Compra");
        if (!r1.success) return;
        compraId = r1.data.compraid;
        // Compra a CONTADO: abrir el Detalle de pago (medios obligatorios) y confirmar con esos medios.
        if ($("compcondicion").value === "CONTADO") {
            hideLoader();
            detallePago.abrir({
                total: r1.data.comptotal,
                moneda: r1.data.compmoneda || monedaActual,
                subtitulo: `${$("compprvrazon").value.trim() || ""} · ${$("compnrofactura").value.trim() || ""}`.trim(),
                contraparteDefault: $("compprvrazon").value.trim() || "",
                onConfirmar: (medios) => void confirmarConMedios(medios)
            });
            return;
        }
        await confirmarCompraStock(null);
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}

// Confirma la compra enviando (o no) los medios de pago del contado.
async function confirmarCompraStock(medios) {
    showLoader();
    try {
        const r2 = await putData(`${confirmarCompra}?id=${compraId}`, medios || [], "Compra");
        if (r2.success) {
            if (medios) detallePago.cerrar();
            showSuccessToast("Guardada", medios ? "Compra registrada y pagada" : "Compra registrada y stock actualizado", 2000);
            volver();
        } else if (!medios) {
            showWarningToast("Revisá", "Se guardó pero no se pudo confirmar el stock; quedó pendiente.", 4000);
            window.location.href = `./nuevacompra.html?id=${compraId}`;
        }
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}
async function confirmarConMedios(medios) {
    const body = medios.map((m) => ({
        cmforma: m.forma, cmimporte: m.importe,
        cbaid: m.cbaid || null, referencia: m.referencia || null, contraparte: m.contraparte || null,
        chqid: m.chqid || null, diferido: !!m.diferido, fecemi: m.fecemi || null, fecpago: m.fecpago || null
    }));
    await confirmarCompraStock(body);
}
function volver() { window.location.href = "./listacompras.html"; }

/* ------- init ------- */
// Breadcrumb propio del editor (menu.js no lo pisa si ya está lleno).
function renderMigas(ultimo) {
    const bc = document.getElementById("breadcrumb");
    if (!bc) return;
    bc.innerHTML = "";
    const back = document.createElement("a");
    back.className = "breadcrumb-item"; back.textContent = "Compras"; back.style.cursor = "pointer";
    back.addEventListener("click", volver);
    const sep = document.createElement("span");
    sep.className = "breadcrumb-separator"; sep.innerHTML = "&rsaquo;";
    const cur = document.createElement("a");
    cur.className = "breadcrumb-item active"; cur.textContent = ultimo;
    bc.append(back, sep, cur);
}

async function init() {
    const idURL = Number(new URLSearchParams(window.location.search).get("id") || 0);
    renderMigas(idURL ? "Compra" : "Nueva Compra");   // sincrónico: antes del evento load del iframe

    configurarInputs();   // solo-dígitos en los inputs data-tipo="numero" (reutilizado de utilidades)
    // Nº de factura: solo dígitos y guiones al tipear; al salir se normaliza a EEE-PPP-NNNNNNN.
    $("compnrofactura").addEventListener("input", (e) => { e.target.value = e.target.value.replace(/[^\d-]/g, ""); });
    $("compnrofactura").addEventListener("blur", (e) => { e.target.value = formatearNroFactura(e.target.value); });

    $("btnAgregarItem").addEventListener("click", agregarItem);
    $("itemForm").addEventListener("submit", (e) => { e.preventDefault(); agregarItem(); });
    // Enter sobre el botón Agregar lo activa (captura antes del Enter global, que si no movería el foco).
    $("itemForm").addEventListener("keydown", (e) => {
        if (e.key === "Enter" && e.target && e.target.id === "btnAgregarItem") {
            e.preventDefault();
            e.stopPropagation();
            agregarItem();
        }
    }, true);
    $("compmoneda").addEventListener("change", () => { monedaActual = $("compmoneda").value || "PYG"; limpiarImportes(); formatearImportes(monedaActual); aplicarTipoCambio(); render(); });
    $("compcondicion").addEventListener("change", toggleCredito);
    $("btnGuardar").addEventListener("click", () => void guardar());
    $("btnCancel").addEventListener("click", volver);

    // Proveedor: Enter con RUC vacío abre el buscador (igual que Facturación Venta); con RUC
    // autocompleta la razón (tenant → padrón) y pasa el foco a Condición. Captura + stopPropagation
    // para que el Enter global (utilidades) no mueva el foco por su cuenta.
    $("compprvruc").addEventListener("keydown", async (e) => {
        if (e.key !== "Enter") return;
        e.preventDefault();
        e.stopPropagation();
        if (!$("compprvruc").value.trim()) { abrirModalProveedor(); return; }
        await buscarProveedorPorRuc();
        $("compcondicion").focus();
    }, true);
    $("compprvruc").addEventListener("change", () => void buscarProveedorPorRuc());
    $("compprvruc").addEventListener("input", () => {
        if ($("compprvruc").value.trim() !== ultimoRucBuscado) ultimoRucBuscado = "";   // permite re-buscar un RUC corregido
        if (selProveedor && $("compprvruc").value.trim() !== selProveedor.ruc) { selProveedor = null; $("compprvrazon").value = ""; }
    });
    $("compprvrazon").addEventListener("click", abrirModalProveedor);

    // Producto: Enter en código o click en producto abre el buscador (igual que Facturación Venta)
    $("codigo").addEventListener("keydown", (e) => { if (e.key === "Enter") { e.preventDefault(); e.stopPropagation(); abrirModalProducto(); } }, true);
    $("codigo").addEventListener("input", () => { if (selProducto && $("codigo").value.trim() !== String(selProducto.proid)) { selProducto = null; $("producto").value = ""; } });
    $("producto").addEventListener("click", abrirModalProducto);

    showLoader();
    try {
        await cargarCombos();
        if (idURL) await cargar(idURL);
        else { $("compfecha").value = hoy(); setEditable(true); render(); }
        formatearImportes(monedaActual);   // costo + tipo de cambio: formateo decimal por moneda
        aplicarTipoCambio();               // bloquea y pone en 0 el T. camb. si es PYG
        formatearCantidades();             // cantidad: decimales siempre, sin depender de la moneda
        $("compfecha").focus();            // el foco inicia en la fecha al entrar
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}

void init();
