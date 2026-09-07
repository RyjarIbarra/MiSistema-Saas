import { crearPago, actualizarPago, getByIdPago, siguienteNumeroPago, cuotasPendientesCompra, listProveedor } from "../../../js/apiEndpoints.js";
import { getData, postData, putData } from "../../../js/apiService.js";
import { cleanupLoader, hideLoader, showLoader } from "../../../js/loader.js";
import { showSuccessToast, showWarningToast } from "../../../js/toast.js";
import { Enter, formatearFecha, importeFormato, quitarFormato, validarCampos } from "../../../js/utilidades.js";
import { cargaOptionsMoneda, cargaOptionsSucursal } from "../../../js/options.js";
import ModalProveedor from "../../componente/ModalProveedor.js";
import DetallePago from "../../componente/DetallePago.js";

const $ = (id) => document.getElementById(id);
const detallePago = new DetallePago();

let todasCuotas = [];         // todas las cuotas del proveedor (cualquier moneda)
let cuotas = [];              // cuotas visibles = filtradas por la moneda elegida
let preSel = new Map();       // ccuid -> importe preseleccionado (modo edición)
let selectedProveedor = null; // {id, ruc, nombre}
let monedaActual = "PYG";
let pagoId = 0;               // > 0 en modo edición (PUT actualizar)
let editable = true;

const modalProveedor = new ModalProveedor({ onSelect: (p) => aplicarProveedor(p) });

cleanupLoader();

function hoy() {
    const f = new Date();
    return `${f.getFullYear()}-${String(f.getMonth() + 1).padStart(2, "0")}-${String(f.getDate()).padStart(2, "0")}`;
}
const fmt = (v) => importeFormato(v || 0, monedaActual);
const redondear2 = (v) => Math.round((Number(v || 0) + Number.EPSILON) * 100) / 100;
const saldoMaxDe = (c) => (c.saldoMax != null ? c.saldoMax : c.ccusaldo);
const normalizarRuc = (v) => String(v || "").replace(/\D/g, "");
const baseRuc = (v) => normalizarRuc(String(v || "").split("-")[0]);
const mapProveedor = (it) => ({ id: it.prvid, ruc: it.prvruc || "", nombre: it.prvrazon || "" });

let ultimoRucBuscado = "";

function handleRucInput() {
    if (!editable) return;
    if ($("pagprvruc").value.trim() !== ultimoRucBuscado) ultimoRucBuscado = "";
    if (selectedProveedor && baseRuc($("pagprvruc").value) !== baseRuc(selectedProveedor.ruc)) {
        selectedProveedor = null;
        $("pagprvrazon").value = "";
        cuotas = []; preSel = new Map(); renderCuotas();
    }
}
async function buscarProveedorPorRuc() {
    if (!editable) return false;
    const valor = $("pagprvruc").value.trim();
    if (baseRuc(valor).length <= 3) return false;
    if (valor === ultimoRucBuscado) return selectedProveedor != null;
    ultimoRucBuscado = valor;
    if (selectedProveedor && baseRuc(selectedProveedor.ruc) === baseRuc(valor)) return true;
    try {
        const resp = await postData(listProveedor, { texto: valor, limit: 20, offset: 0 }, "Proveedor");
        if (resp.success) {
            const match = (resp.objectsList || []).find((it) => baseRuc(it.prvruc) === baseRuc(valor));
            if (match) { await aplicarProveedor(mapProveedor(match)); return true; }
        }
    } catch (e) { console.error(e); }
    modalProveedor.abrir({ query: valor, onSelect: (p) => aplicarProveedor(p) });
    return false;
}
async function handleRucEnter(e) {
    if (e.key !== "Enter") return;
    e.preventDefault();
    e.stopPropagation();
    if (!$("pagprvruc").value.trim()) { modalProveedor.abrir({ query: "", onSelect: (p) => aplicarProveedor(p) }); return; }
    const ok = await buscarProveedorPorRuc();
    if (ok) $("pagobserva").focus();
}

async function aplicarProveedor(p) {
    if (!p || !editable) return;
    selectedProveedor = { id: p.id, ruc: p.ruc || "", nombre: p.nombre || "" };
    $("pagprvruc").value = p.ruc === "0" ? "" : (p.ruc || "");
    $("pagprvrazon").value = p.nombre || "";
    ultimoRucBuscado = $("pagprvruc").value.trim();
    preSel = new Map();
    await cargarCuotas(p.id);
}

function filtrarYRender() {
    const suc = String($("pagsucursal").value || "").trim();
    cuotas = todasCuotas.filter((c) =>
        (c.ccumoneda || "PYG") === monedaActual &&
        (!suc || String(c.ccuestab || "").trim() === suc));
    renderCuotas();
}
function aplicarMoneda() {
    monedaActual = $("pagmoneda").value || "PYG";
    filtrarYRender();
}

async function cargarCuotas(prvid) {
    showLoader();
    try {
        const r = await getData(`${cuotasPendientesCompra}?prvid=${prvid}`, "Cuota");
        todasCuotas = (r.success ? (r.objectsList || []) : []).map((c) => ({ ...c, saldoMax: c.ccusaldo }));
        if (todasCuotas.length && !todasCuotas.some((c) => (c.ccumoneda || "PYG") === monedaActual)) {
            monedaActual = todasCuotas[0].ccumoneda || "PYG";
            $("pagmoneda").value = monedaActual;
        }
        filtrarYRender();
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}

function renderCuotas() {
    const tb = $("cuotasBody");
    if (!cuotas.length) {
        tb.innerHTML = `<tr class="sm"><td colspan="7"><div class="empty-detail"><div><i class="fa-solid fa-circle-check"></i><p>El proveedor no tiene cuotas pendientes</p></div></div></td></tr>`;
        actualizarTotal();
        return;
    }
    tb.innerHTML = cuotas.map((c, i) => {
        const sel = preSel.has(c.ccuid);
        const imp = sel ? preSel.get(c.ccuid) : saldoMaxDe(c);
        return `
        <tr class="sm">
            <td style="width:6%; text-align:center;"><label class="checkbox-field" style="display:inline-flex;"><input type="checkbox" class="pag-sel" data-idx="${i}" ${sel ? "checked" : ""}></label></td>
            <td style="width:15%;">${c.tipodoc || ""}</td>
            <td style="width:18%;">${c.nrocomp || ""}</td>
            <td style="width:9%;" class="text-right">${c.ccunumero}${c.ccucantcuotas ? "/" + c.ccucantcuotas : ""}</td>
            <td style="width:14%;">${c.ccufecvto ? formatearFecha(c.ccufecvto) : ""}</td>
            <td style="width:18%;" class="text-right">${fmt(saldoMaxDe(c))}</td>
            <td style="width:20%;" class="text-right"><input type="text" class="form-control input-estilizado pag-imp" data-idx="${i}" value="${fmt(imp)}" style="text-align:right;" ${sel ? "" : "disabled"}></td>
        </tr>`;
    }).join("");

    tb.querySelectorAll(".pag-sel").forEach((chk) => chk.addEventListener("change", (e) => {
        const idx = Number(e.target.dataset.idx);
        const imp = tb.querySelector(`.pag-imp[data-idx="${idx}"]`);
        imp.disabled = !e.target.checked;
        actualizarTotal();
    }));
    tb.querySelectorAll(".pag-imp").forEach((inp) => {
        inp.addEventListener("input", actualizarTotal);
        inp.addEventListener("blur", (e) => {
            const idx = Number(e.target.dataset.idx);
            let val = quitarFormato(e.target.value, monedaActual) || 0;
            const max = saldoMaxDe(cuotas[idx]);
            if (val > max) val = max;
            e.target.value = fmt(val);
            actualizarTotal();
        });
    });
    actualizarTotal();
}

function filasSeleccionadas() {
    const tb = $("cuotasBody");
    const res = [];
    tb.querySelectorAll(".pag-sel").forEach((chk) => {
        if (!chk.checked) return;
        const idx = Number(chk.dataset.idx);
        const imp = quitarFormato(tb.querySelector(`.pag-imp[data-idx="${idx}"]`).value, monedaActual) || 0;
        res.push({ cuota: cuotas[idx], importe: imp });
    });
    return res;
}

function actualizarTotal() {
    const total = filasSeleccionadas().reduce((a, r) => a + r.importe, 0);
    $("pagTotal").textContent = fmt(total);
}

// "Pagar" valida y abre la ventana de detalle de pago (formas de pago).
function guardar() {
    if (!editable) return;
    if (!validarCampos($("pagForm"))) return;
    if (!selectedProveedor?.id) { showWarningToast("Proveedor", "Elegí un proveedor.", 2500); return; }
    const sel = filasSeleccionadas();
    if (!sel.length) { showWarningToast("Sin cuotas", "Seleccioná al menos una cuota a pagar.", 3000); return; }
    for (const r of sel) {
        if (r.importe <= 0) { showWarningToast("Importe", "El importe a pagar debe ser mayor a cero.", 3000); return; }
    }
    const total = sel.reduce((a, r) => a + r.importe, 0);
    detallePago.abrir({
        total, moneda: monedaActual,
        subtitulo: `${selectedProveedor?.nombre || ""} · Pago ${$("pagnropago").value.trim() || ""}`.trim(),
        conceptoDefault: $("pagobserva").value.trim(),
        contraparteDefault: selectedProveedor?.nombre || "",
        onConfirmar: (medios) => void enviarPago(sel, medios)
    });
}

// Envía el pago con su detalle de cuotas y los medios de pago.
async function enviarPago(sel, medios) {
    const body = {
        pagid: pagoId,
        pagnropago: $("pagnropago").value.trim() || null,
        pagfecha: $("pagfecha").value || null,
        pagsucursal: $("pagsucursal").value || null,
        pagprvid: selectedProveedor.id,
        pagprvrazon: selectedProveedor.nombre || null,
        pagprvruc: selectedProveedor.ruc || null,
        pagmoneda: monedaActual,
        pagobserva: $("pagobserva").value.trim() || null,
        detalle: sel.map((r) => ({
            pdcuoid: r.cuota.ccuid,
            pdcompraid: r.cuota.ccucompraid,
            pdnrocomp: r.cuota.nrocomp,
            pdnrocuota: r.cuota.ccunumero,
            pdvencimiento: r.cuota.ccufecvto,
            pdimporte: r.importe
        })),
        medios: medios.map((m) => ({
            pmforma: m.forma,
            pmimporte: m.importe,
            cbaid: m.cbaid || null,
            concepto: $("pagobserva").value.trim() || null,
            referencia: m.referencia || null,
            contraparte: m.contraparte || null,
            chqid: m.chqid || null,
            diferido: !!m.diferido,
            fecemi: m.fecemi || null,
            fecpago: m.fecpago || null
        }))
    };
    showLoader();
    try {
        const r = pagoId ? await putData(actualizarPago, body, "Pago") : await postData(crearPago, body, "Pago");
        if (r.success) { detallePago.cerrar(); showSuccessToast("Guardado", pagoId ? "Pago modificado" : "Pago registrado", 2000); volver(); }
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}


function volver() { window.location.href = "./listapagos.html"; }

// Carga un pago. Si está EMITIDO se abre para modificar; si no, en solo lectura.
async function cargarPago(id) {
    const r = await getData(`${getByIdPago}?id=${id}`, "Pago");
    if (!r.success) { showWarningToast("No encontrado", "El pago no existe.", 3000); return; }
    const pag = r.data;
    monedaActual = pag.pagmoneda || "PYG";
    selectedProveedor = { id: pag.pagprvid, ruc: pag.pagprvruc || "", nombre: pag.pagprvrazon || "" };
    $("pagnropago").value = pag.pagnropago || "";
    $("pagfecha").value = pag.pagfecha || "";
    if (pag.pagsucursal) $("pagsucursal").value = pag.pagsucursal;
    $("pagprvruc").value = pag.pagprvruc || "";
    $("pagprvrazon").value = pag.pagprvrazon || "";
    $("pagobserva").value = pag.pagobserva || "";

    const soloVista = new URLSearchParams(window.location.search).get("ver") === "1";
    if (pag.pagestado === "EMITIDO" && !soloVista) {
        pagoId = pag.pagid; editable = true;
        $("pagTitle").textContent = `Modificar Pago Nº ${pag.pagnropago || ""}`;
        await cargarCuotasParaEdicion(pag);
        $("pagfecha").focus();
        return;
    }

    // Solo lectura (anulado).
    pagoId = pag.pagid; editable = false;
    $("pagTitle").textContent = `Pago Nº ${pag.pagnropago || ""}`;
    $("cuotasTitulo").textContent = "Cuotas pagadas";
    $("pagmoneda").value = monedaActual;
    ["pagnropago", "pagfecha", "pagsucursal", "pagprvruc", "pagmoneda", "pagobserva"].forEach((el) => {
        const n = $(el);
        if (n.tagName === "SELECT") { n.style.pointerEvents = "none"; n.tabIndex = -1; } else n.readOnly = true;
    });
    $("btnBuscarProveedor").style.display = "none";
    $("btnGuardar").style.display = "none";
    const det = pag.detalle || [];
    const tb = $("cuotasBody");
    tb.innerHTML = det.length ? det.map((d) => `
        <tr class="sm">
            <td style="width:6%;"></td>
            <td style="width:15%;"></td>
            <td style="width:18%;">${d.pdnrocomp || ""}</td>
            <td style="width:9%;" class="text-right">${d.pdnrocuota ?? ""}</td>
            <td style="width:14%;">${d.pdvencimiento ? formatearFecha(d.pdvencimiento) : ""}</td>
            <td style="width:18%;" class="text-right">${fmt(d.pdimporte)}</td>
            <td style="width:20%;" class="text-right">${fmt(d.pdimporte)}</td>
        </tr>`).join("") : `<tr class="sm"><td colspan="7"></td></tr>`;
    $("pagTotal").textContent = fmt(pag.pagtotal);
}

// Cuotas para editar: pendientes del proveedor + las pagadas por este pago (con su importe sumado al tope).
async function cargarCuotasParaEdicion(pag) {
    showLoader();
    try {
        const r = await getData(`${cuotasPendientesCompra}?prvid=${pag.pagprvid}`, "Cuota");
        const pend = (r.success ? (r.objectsList || []) : []).map((c) => ({ ...c, saldoMax: c.ccusaldo }));
        const porId = new Map(pend.map((c) => [c.ccuid, c]));
        preSel = new Map();
        (pag.detalle || []).forEach((d) => {
            const existente = porId.get(d.pdcuoid);
            if (existente) {
                existente.saldoMax = Math.round((existente.ccusaldo + d.pdimporte) * 100) / 100;
            } else {
                const nueva = {
                    ccuid: d.pdcuoid, ccucompraid: d.pdcompraid, nrocomp: d.pdnrocomp,
                    ccunumero: d.pdnrocuota, ccucantcuotas: 0, ccufecvto: d.pdvencimiento,
                    ccumonto: d.pdimporte, ccusaldo: 0, saldoMax: d.pdimporte, ccumoneda: monedaActual
                };
                porId.set(d.pdcuoid, nueva);
                pend.push(nueva);
            }
            preSel.set(d.pdcuoid, d.pdimporte);
        });
        todasCuotas = pend;
        monedaActual = pag.pagmoneda || "PYG";
        $("pagmoneda").value = monedaActual;
        filtrarYRender();
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}

async function init() {
    Enter();
    $("pagsucursal").innerHTML = await cargaOptionsSucursal();
    $("pagmoneda").innerHTML = await cargaOptionsMoneda();
    monedaActual = $("pagmoneda").value || "PYG";
    $("pagmoneda").addEventListener("change", aplicarMoneda);
    $("pagsucursal").addEventListener("change", filtrarYRender);
    $("pagprvruc").addEventListener("input", handleRucInput);
    $("pagprvruc").addEventListener("keydown", handleRucEnter, true);
    $("pagprvruc").addEventListener("blur", () => { void buscarProveedorPorRuc(); });
    $("btnBuscarProveedor").addEventListener("click", () => { if (editable) modalProveedor.abrir({ query: "", onSelect: (p) => aplicarProveedor(p) }); });
    $("pagprvrazon").addEventListener("click", () => { if (editable) modalProveedor.abrir({ query: "", onSelect: (p) => aplicarProveedor(p) }); });
    $("btnGuardar").addEventListener("click", () => guardar());
    $("btnCancel").addEventListener("click", volver);

    const idURL = Number(new URLSearchParams(window.location.search).get("id") || 0);
    if (idURL) { await cargarPago(idURL); }
    else {
        $("pagfecha").value = hoy();
        try {
            const r = await getData(siguienteNumeroPago, "Pago");
            if (r.success && r.data) $("pagnropago").value = r.data;
        } catch (e) { console.error(e); }
        $("pagfecha").focus();
    }
}

void init();
