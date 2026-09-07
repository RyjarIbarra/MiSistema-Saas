import { crearRecibo, actualizarRecibo, getByIdRecibo, siguienteNumeroRecibo, cuotasPendientesDocumento, listClientes } from "../../../js/apiEndpoints.js";
import { getData, postData, putData } from "../../../js/apiService.js";
import { cleanupLoader, hideLoader, showLoader } from "../../../js/loader.js";
import { showSuccessToast, showWarningToast } from "../../../js/toast.js";
import { Enter, formatearFecha, importeFormato, quitarFormato, validarCampos } from "../../../js/utilidades.js";
import { cargaOptionsMoneda, cargaOptionsSucursal } from "../../../js/options.js";
import ModalCliente from "../../componente/ModalCliente.js";
import DetalleCobro from "../../componente/DetalleCobro.js";

const $ = (id) => document.getElementById(id);
const detalleCobro = new DetalleCobro();

let todasCuotas = [];         // todas las cuotas del cliente (cualquier moneda)
let cuotas = [];              // cuotas visibles = filtradas por la moneda elegida
let preSel = new Map();       // dcuid -> importe preseleccionado (modo edición)
let selectedCliente = null;   // {id, ruc, nombre}
let monedaActual = "PYG";
let reciboId = 0;             // > 0 en modo edición (PUT actualizar)
let editable = true;

const modalCliente = new ModalCliente({ onSelect: (c) => aplicarCliente(c) });

cleanupLoader();

function hoy() {
    const f = new Date();
    return `${f.getFullYear()}-${String(f.getMonth() + 1).padStart(2, "0")}-${String(f.getDate()).padStart(2, "0")}`;
}
const fmt = (v) => importeFormato(v || 0, monedaActual);
const redondear2 = (v) => Math.round((Number(v || 0) + Number.EPSILON) * 100) / 100;
const saldoMaxDe = (c) => (c.saldoMax != null ? c.saldoMax : c.dcusaldo);
const normalizarRuc = (v) => String(v || "").replace(/\D/g, "");
const baseRuc = (v) => normalizarRuc(String(v || "").split("-")[0]);   // parte del RUC sin el dígito verificador
const mapCliente = (it) => ({ id: it.cliid, ruc: it.cliruc || "", nombre: it.clinom || "" });

let ultimoRucBuscado = "";   // evita que Enter + blur disparen la búsqueda (y el toast) dos veces

// RUC: misma funcionalidad que Facturación Venta pero SOLO contra el tenant (sin padrón). Funciona
// con o sin dígito verificador; si no encuentra el cliente, abre el buscador.
function handleRucInput() {
    if (!editable) return;
    if ($("cobcliruc").value.trim() !== ultimoRucBuscado) ultimoRucBuscado = "";   // permite re-buscar
    if (selectedCliente && baseRuc($("cobcliruc").value) !== baseRuc(selectedCliente.ruc)) {
        selectedCliente = null;
        $("cobclinombre").value = "";
        cuotas = []; preSel = new Map(); renderCuotas();
    }
}
async function buscarClientePorRuc() {
    if (!editable) return false;
    const valor = $("cobcliruc").value.trim();
    if (baseRuc(valor).length <= 3) return false;
    if (valor === ultimoRucBuscado) return selectedCliente != null;   // ya se buscó este RUC
    ultimoRucBuscado = valor;
    // Si ya está resuelto ese cliente (ignorando el DV), no re-buscar.
    if (selectedCliente && baseRuc(selectedCliente.ruc) === baseRuc(valor)) return true;
    try {
        const resp = await postData(listClientes, { texto: valor, limit: 20, offset: 0 }, "Cliente");
        if (resp.success) {
            const match = (resp.objectsList || []).find((it) => baseRuc(it.cliruc) === baseRuc(valor));
            if (match) { await aplicarCliente(mapCliente(match)); return true; }
        }
    } catch (e) { console.error(e); }
    // No encontrado en el tenant → abrir el buscador con el RUC como filtro.
    modalCliente.abrir({ query: valor, onSelect: (c) => aplicarCliente(c) });
    return false;
}
async function handleRucEnter(e) {
    if (e.key !== "Enter") return;
    e.preventDefault();
    e.stopPropagation();
    if (!$("cobcliruc").value.trim()) { modalCliente.abrir({ query: "", onSelect: (c) => aplicarCliente(c) }); return; }
    const ok = await buscarClientePorRuc();
    if (ok) $("cobobserva").focus();
}

async function aplicarCliente(c) {
    if (!c || !editable) return;
    selectedCliente = { id: c.id, ruc: c.ruc || "", nombre: c.nombre || "" };
    $("cobcliruc").value = c.ruc === "0" ? "" : (c.ruc || "");
    $("cobclinombre").value = c.nombre || "";
    ultimoRucBuscado = $("cobcliruc").value.trim();
    preSel = new Map();
    await cargarCuotas(c.id);
}

// Filtra las cuotas por la moneda y la sucursal elegidas y re-renderiza.
function filtrarYRender() {
    const suc = String($("cobsucursal").value || "").trim();
    cuotas = todasCuotas.filter((c) =>
        (c.dcumoneda || "PYG") === monedaActual &&
        (!suc || String(c.docestab || "").trim() === suc));
    renderCuotas();
}
function aplicarMoneda() {
    monedaActual = $("cobmoneda").value || "PYG";
    filtrarYRender();
}

async function cargarCuotas(cliid) {
    showLoader();
    try {
        const r = await getData(`${cuotasPendientesDocumento}?cliid=${cliid}`, "Cuota");
        todasCuotas = (r.success ? (r.objectsList || []) : []).map((c) => ({ ...c, saldoMax: c.dcusaldo }));
        // Si la moneda elegida no tiene cuotas, cambiar a la de la primera cuota disponible.
        if (todasCuotas.length && !todasCuotas.some((c) => (c.dcumoneda || "PYG") === monedaActual)) {
            monedaActual = todasCuotas[0].dcumoneda || "PYG";
            $("cobmoneda").value = monedaActual;
        }
        filtrarYRender();
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}

function renderCuotas() {
    const tb = $("cuotasBody");
    if (!cuotas.length) {
        tb.innerHTML = `<tr class="sm"><td colspan="7"><div class="empty-detail"><div><i class="fa-solid fa-circle-check"></i><p>El cliente no tiene cuotas pendientes</p></div></div></td></tr>`;
        actualizarTotal();
        return;
    }
    tb.innerHTML = cuotas.map((c, i) => {
        const sel = preSel.has(c.dcuid);
        const imp = sel ? preSel.get(c.dcuid) : saldoMaxDe(c);
        return `
        <tr class="sm">
            <td style="width:6%; text-align:center;"><label class="checkbox-field" style="display:inline-flex;"><input type="checkbox" class="cob-sel" data-idx="${i}" ${sel ? "checked" : ""}></label></td>
            <td style="width:15%;">${c.tipodoc || ""}</td>
            <td style="width:18%;">${c.nrofactura || ""}</td>
            <td style="width:9%;" class="text-right">${c.dcunumero}${c.dcucantcuotas ? "/" + c.dcucantcuotas : ""}</td>
            <td style="width:14%;">${c.dcufecvto ? formatearFecha(c.dcufecvto) : ""}</td>
            <td style="width:18%;" class="text-right">${fmt(saldoMaxDe(c))}</td>
            <td style="width:20%;" class="text-right"><input type="text" class="form-control input-estilizado cob-imp" data-idx="${i}" value="${fmt(imp)}" style="text-align:right;" ${sel ? "" : "disabled"}></td>
        </tr>`;
    }).join("");

    tb.querySelectorAll(".cob-sel").forEach((chk) => chk.addEventListener("change", (e) => {
        const idx = Number(e.target.dataset.idx);
        const imp = tb.querySelector(`.cob-imp[data-idx="${idx}"]`);
        imp.disabled = !e.target.checked;
        actualizarTotal();
    }));
    tb.querySelectorAll(".cob-imp").forEach((inp) => {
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
    tb.querySelectorAll(".cob-sel").forEach((chk) => {
        if (!chk.checked) return;
        const idx = Number(chk.dataset.idx);
        const imp = quitarFormato(tb.querySelector(`.cob-imp[data-idx="${idx}"]`).value, monedaActual) || 0;
        res.push({ cuota: cuotas[idx], importe: imp });
    });
    return res;
}

function actualizarTotal() {
    const total = filasSeleccionadas().reduce((a, r) => a + r.importe, 0);
    $("cobTotal").textContent = fmt(total);
}

// "Cobrar" valida y abre la ventana de detalle de cobro (formas de pago).
function guardar() {
    if (!editable) return;
    if (!validarCampos($("cobForm"))) return;
    if (!selectedCliente?.id) { showWarningToast("Cliente", "Elegí un cliente.", 2500); return; }
    const sel = filasSeleccionadas();
    if (!sel.length) { showWarningToast("Sin cuotas", "Seleccioná al menos una cuota a cobrar.", 3000); return; }
    for (const r of sel) {
        if (r.importe <= 0) { showWarningToast("Importe", "El importe a cobrar debe ser mayor a cero.", 3000); return; }
    }
    const total = sel.reduce((a, r) => a + r.importe, 0);
    detalleCobro.abrir({
        total, moneda: monedaActual,
        subtitulo: `${selectedCliente?.nombre || ""} · Recibo ${$("cobnrocobro").value.trim() || ""}`.trim(),
        conceptoDefault: $("cobobserva").value.trim(),
        contraparteDefault: selectedCliente?.nombre || "",
        onConfirmar: (medios) => void enviarRecibo(sel, medios)
    });
}

// Envía el recibo con su detalle de cuotas y los medios de pago.
async function enviarRecibo(sel, medios) {
    const body = {
        recid: reciboId,
        recnrocobro: $("cobnrocobro").value.trim() || null,
        recfecha: $("cobfecha").value || null,
        recsucursal: $("cobsucursal").value || null,
        reccliid: selectedCliente.id,
        reclirazon: selectedCliente.nombre || null,
        recliruc: selectedCliente.ruc || null,
        recmoneda: monedaActual,
        recobserva: $("cobobserva").value.trim() || null,
        detalle: sel.map((r) => ({
            rdcuoid: r.cuota.dcuid,
            rddocid: r.cuota.dcudocid,
            rdnrofactura: r.cuota.nrofactura,
            rdnrocuota: r.cuota.dcunumero,
            rdvencimiento: r.cuota.dcufecvto,
            rdimporte: r.importe
        })),
        medios: medios.map((m) => ({
            rmforma: m.forma,
            rmimporte: m.importe,
            cbaid: m.cbaid || null,
            concepto: $("cobobserva").value.trim() || null,
            referencia: m.referencia || null,
            contraparte: m.contraparte || null,
            chbanid: m.chbanid || null,
            chnumero: m.chnumero || null,
            chcuenta: m.chcuenta || null,
            chlibrador: m.chlibrador || null,
            chlibruc: m.chlibruc || null,
            chdiferido: !!m.chdiferido,
            chfecemi: m.chfecemi || null,
            chfecpago: m.chfecpago || null
        }))
    };
    showLoader();
    try {
        const r = reciboId ? await putData(actualizarRecibo, body, "Recibo") : await postData(crearRecibo, body, "Recibo");
        if (r.success) { detalleCobro.cerrar(); showSuccessToast("Guardado", reciboId ? "Cobro modificado" : "Cobro registrado", 2000); volver(); }
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}


function volver() { window.location.href = "./listacobros.html"; }

// Carga un recibo. Si está EMITIDO se abre para modificar; si no, en solo lectura.
async function cargarRecibo(id) {
    const r = await getData(`${getByIdRecibo}?id=${id}`, "Recibo");
    if (!r.success) { showWarningToast("No encontrado", "El recibo no existe.", 3000); return; }
    const rec = r.data;
    monedaActual = rec.recmoneda || "PYG";
    selectedCliente = { id: rec.reccliid, ruc: rec.recliruc || "", nombre: rec.reclirazon || "" };
    $("cobnrocobro").value = rec.recnrocobro || "";
    $("cobfecha").value = rec.recfecha || "";
    if (rec.recsucursal) $("cobsucursal").value = rec.recsucursal;
    $("cobcliruc").value = rec.recliruc || "";
    $("cobclinombre").value = rec.reclirazon || "";
    $("cobobserva").value = rec.recobserva || "";

    const soloVista = new URLSearchParams(window.location.search).get("ver") === "1";
    if (rec.recestado === "EMITIDO" && !soloVista) {
        // Modo edición: título, y merge de cuotas pendientes + las cobradas por este recibo.
        reciboId = rec.recid; editable = true;
        $("cobTitle").textContent = `Modificar Recibo Nº ${rec.recnrocobro || ""}`;
        await cargarCuotasParaEdicion(rec);
        $("cobfecha").focus();
        return;
    }

    // Solo lectura (anulado).
    reciboId = rec.recid; editable = false;
    $("cobTitle").textContent = `Recibo Nº ${rec.recnrocobro || ""}`;
    $("cuotasTitulo").textContent = "Cuotas cobradas";
    $("cobmoneda").value = monedaActual;
    ["cobnrocobro", "cobfecha", "cobsucursal", "cobcliruc", "cobmoneda", "cobobserva"].forEach((el) => {
        const n = $(el);
        if (n.tagName === "SELECT") { n.style.pointerEvents = "none"; n.tabIndex = -1; } else n.readOnly = true;
    });
    $("btnBuscarCliente").style.display = "none";
    $("btnGuardar").style.display = "none";
    const det = rec.detalle || [];
    const tb = $("cuotasBody");
    tb.innerHTML = det.length ? det.map((d) => `
        <tr class="sm">
            <td style="width:6%;"></td>
            <td style="width:15%;"></td>
            <td style="width:18%;">${d.rdnrofactura || ""}</td>
            <td style="width:9%;" class="text-right">${d.rdnrocuota ?? ""}</td>
            <td style="width:14%;">${d.rdvencimiento ? formatearFecha(d.rdvencimiento) : ""}</td>
            <td style="width:18%;" class="text-right">${fmt(d.rdimporte)}</td>
            <td style="width:20%;" class="text-right">${fmt(d.rdimporte)}</td>
        </tr>`).join("") : `<tr class="sm"><td colspan="7"></td></tr>`;
    $("cobTotal").textContent = fmt(rec.rectotal);
}

// Cuotas para editar: pendientes del cliente + las cobradas por este recibo (con su importe sumado al tope).
async function cargarCuotasParaEdicion(rec) {
    showLoader();
    try {
        const r = await getData(`${cuotasPendientesDocumento}?cliid=${rec.reccliid}`, "Cuota");
        const pend = (r.success ? (r.objectsList || []) : []).map((c) => ({ ...c, saldoMax: c.dcusaldo }));
        const porId = new Map(pend.map((c) => [c.dcuid, c]));
        preSel = new Map();
        (rec.detalle || []).forEach((d) => {
            const existente = porId.get(d.rdcuoid);
            if (existente) {
                existente.saldoMax = Math.round((existente.dcusaldo + d.rdimporte) * 100) / 100;
            } else {
                const nueva = {
                    dcuid: d.rdcuoid, dcudocid: d.rddocid, nrofactura: d.rdnrofactura,
                    dcunumero: d.rdnrocuota, dcucantcuotas: 0, dcufecvto: d.rdvencimiento,
                    dcumonto: d.rdimporte, dcusaldo: 0, saldoMax: d.rdimporte, dcumoneda: monedaActual
                };
                porId.set(d.rdcuoid, nueva);
                pend.push(nueva);
            }
            preSel.set(d.rdcuoid, d.rdimporte);
        });
        todasCuotas = pend;
        monedaActual = rec.recmoneda || "PYG";
        $("cobmoneda").value = monedaActual;
        filtrarYRender();
    } catch (e) { console.error(e); }
    finally { hideLoader(); }
}

async function init() {
    Enter();   // Enter mueve el foco al siguiente campo (mismo comportamiento que el resto del sistema)
    $("cobsucursal").innerHTML = await cargaOptionsSucursal();
    $("cobmoneda").innerHTML = await cargaOptionsMoneda();
    monedaActual = $("cobmoneda").value || "PYG";
    $("cobmoneda").addEventListener("change", aplicarMoneda);
    $("cobsucursal").addEventListener("change", filtrarYRender);
    // RUC: input/keydown/blur como en Facturación Venta (captura para ganarle al Enter global).
    $("cobcliruc").addEventListener("input", handleRucInput);
    $("cobcliruc").addEventListener("keydown", handleRucEnter, true);
    $("cobcliruc").addEventListener("blur", () => { void buscarClientePorRuc(); });
    $("btnBuscarCliente").addEventListener("click", () => { if (editable) modalCliente.abrir({ query: "", onSelect: (c) => aplicarCliente(c) }); });
    $("cobclinombre").addEventListener("click", () => { if (editable) modalCliente.abrir({ query: "", onSelect: (c) => aplicarCliente(c) }); });
    $("btnGuardar").addEventListener("click", () => guardar());
    $("btnCancel").addEventListener("click", volver);

    const idURL = Number(new URLSearchParams(window.location.search).get("id") || 0);
    if (idURL) { await cargarRecibo(idURL); }
    else {
        $("cobfecha").value = hoy();
        try {
            const r = await getData(siguienteNumeroRecibo, "Recibo");
            if (r.success && r.data) $("cobnrocobro").value = r.data;
        } catch (e) { console.error(e); }
        $("cobfecha").focus();
    }
}

void init();
