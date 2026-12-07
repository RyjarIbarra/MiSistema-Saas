import {
    listMovimiento, registrarMovimiento, actualizarMovimiento, eliminarMovimiento, saldoCuenta,
    listCuentaBancaria, listTipoMovimiento
} from "../../js/apiEndpoints.js";
import { getData, postData, putData, deleteData } from "../../js/apiService.js";
import { cleanupLoader, hideLoader, showLoader } from "../../js/loader.js";
import { showSuccessToast, showWarningToast } from "../../js/toast.js";
import { confirmDelete } from "../../js/confirm.js";
import { calcularFilasVisibles, dataRequiredClear, Enter, importeFormato, formatearImportes, limpiarImportes, quitarFormato, formatearFecha, validarCampos, ICON_VER, ICON_EDITAR, ICON_ELIMINAR } from "../../js/utilidades.js";

const $ = (id) => document.getElementById(id);
const COMBO_FILTER = { texto: "", limit: 1000, offset: 0 };

let cuentaId = 0;
let monedaActual = "PYG";
let editId = 0;            // 0 = alta; >0 = edición de un movimiento manual
const tiposMap = {};

const s = { page: 1, batch: 0, cache: [], total: 0 };
const filtro = { cbaid: 0, texto: "", limit: 0, offset: 0, fechaDesde: null, fechaHasta: null };

Enter();
cleanupLoader();

const ROWS_PER_PAGE = calcularFilasVisibles() || 8;
const PAGES_PER_BATCH = 10;
const RECORDS_PER_BATCH = ROWS_PER_PAGE * PAGES_PER_BATCH;

function fmt(n) { return importeFormato(n || 0, monedaActual); }

async function cargarCuentas() {
    const r = await postData(listCuentaBancaria, COMBO_FILTER, "Cuenta bancaria");
    const cuentas = (r.objectsList || []).filter((c) => c.cbaactivo !== false);
    $("cuentaSel").innerHTML = '<option value="">Seleccionar cuenta...</option>' +
        cuentas.map((c) => `<option value="${c.cbaid}" data-moneda="${c.cbamoneda}">${c.cbaalias} (${c.bannombre || ""} · ${c.cbamoneda})</option>`).join("");
}

async function cargarTipos() {
    const r = await postData(listTipoMovimiento, COMBO_FILTER, "Tipo de movimiento");
    const tipos = (r.objectsList || []).filter((t) => t.tmoactivo && t.tmomanual && !t.tmotransfer);
    tipos.forEach((t) => { tiposMap[t.tmocodigo] = t; });
    $("mbatipo").innerHTML = '<option value="">Seleccionar...</option>' +
        tipos.sort((a, b) => a.tmoorden - b.tmoorden).map((t) => `<option value="${t.tmocodigo}">${t.tmodescri} (${t.tmosigno === 1 ? "+" : "-"})</option>`).join("");
}

async function cargarSaldo() {
    if (!cuentaId) { $("saldoCard").style.display = "none"; return; }
    const r = await getData(`${saldoCuenta}?cbaid=${cuentaId}`, "Saldo");
    if (!r.success || !r.data) { $("saldoCard").style.display = "none"; return; }
    const d = r.data;
    $("saldoIni").textContent = fmt(d.cbasaldoini);
    $("saldoMov").textContent = fmt(d.movimientos);
    $("saldoAct").textContent = fmt(d.saldo);
    $("saldoAct").style.color = Number(d.saldo) < 0 ? "#dc2626" : "#16a34a";
    $("saldoUlt").textContent = d.ultimoMovimiento ? formatearFecha(d.ultimoMovimiento) : "—";
    $("saldoCard").style.display = "flex";
}

async function loadBatch(batchNumber) {
    filtro.cbaid = cuentaId;
    filtro.texto = $("searchInput").value.trim();
    filtro.limit = RECORDS_PER_BATCH;
    filtro.offset = batchNumber * RECORDS_PER_BATCH;
    const r = await postData(listMovimiento, filtro, "Movimiento");
    if (r.success) { s.batch = batchNumber; s.cache = r.objectsList || []; s.total = r.totalRecords || 0; }
}

function renderPag(totalPages) {
    const cont = $("movPages");
    cont.innerHTML = "";
    const items = [];
    const safe = Math.max(1, totalPages);
    if (safe <= 4) { for (let p = 1; p <= safe; p += 1) items.push(p); }
    else if (s.page <= 2) items.push(1, 2, 3, "ellipsis", safe);
    else if (s.page >= safe - 1) items.push(1, "ellipsis", safe - 2, safe - 1, safe);
    else items.push(s.page - 1, s.page, s.page + 1, "ellipsis", safe);
    items.forEach((item) => {
        const b = document.createElement("button");
        b.type = "button";
        if (item === "ellipsis") { b.className = "pagination-ellipsis no-cursor"; b.disabled = true; b.textContent = "..."; cont.appendChild(b); return; }
        b.textContent = String(item);
        if (Number(item) === s.page) b.classList.add("active", "no-cursor");
        else b.addEventListener("click", async () => { const t = Number(item); const nb = Math.floor((t - 1) / PAGES_PER_BATCH); if (nb !== s.batch) await loadBatch(nb); renderPage(t); });
        cont.appendChild(b);
    });
    $("movPrimero").disabled = s.page <= 1;
    $("movAnterior").disabled = s.page <= 1;
    $("movSiguiente").disabled = s.page >= safe;
    $("movUltimo").disabled = s.page >= safe;
}

const ORIGEN_UI = {
    MANUAL: "Manual", TRASPASO: "Traspaso", CHEQUE_PROPIO: "Cheque propio",
    CHEQUE_TERCERO: "Cheque de tercero", ORDEN_PAGO: "Orden de pago", COBRANZA: "Cobranza",
    PAGO: "Pago", IMPORTADO: "Extracto importado"
};

// Todas las filas tienen "Ver" (detalle de solo lectura). Un movimiento MANUAL vigente además
// se puede modificar/eliminar mientras no esté conciliado (lo valida el backend).
function accionesMov(m, anulado) {
    const verBtn = `<button class="btn-icon" data-ver="${m.mbaid}" title="Ver">${ICON_VER}</button>`;
    const origen = m.mbaorigen || "MANUAL";
    if (origen === "MANUAL" && !anulado) {
        return verBtn +
               `<button class="btn-icon" data-editar="${m.mbaid}" title="Modificar">${ICON_EDITAR}</button>` +
               `<button class="btn-icon" data-eliminar="${m.mbaid}" title="Eliminar" style="color:#dc2626;">${ICON_ELIMINAR}</button>`;
    }
    return verBtn;
}

function renderTable(data) {
    const tbody = $("tablaMov");
    tbody.innerHTML = "";
    if (data.length === 0) {
        hideLoader();
        tbody.innerHTML = `<tr><td colspan="8"><div class="empty-state"><i class="fa-solid fa-book"></i><h3>Sin movimientos</h3><p>${cuentaId ? "Registrá el primer movimiento de esta cuenta." : "Seleccioná una cuenta para ver su libro."}</p></div></td></tr>`;
        return;
    }
    data.forEach((m) => {
        const anulado = m.mbaestado === "ANULADO";
        const color = m.tmosigno === 1 ? "#16a34a" : "#dc2626";
        const signo = m.tmosigno === 1 ? "+" : "−";
        const fila = document.createElement("tr");
        fila.classList.add("sm");
        if (anulado) fila.style.opacity = "0.55";
        fila.innerHTML = `
            <td data-label="Fecha">${m.mbafecha ? formatearFecha(m.mbafecha) : ""}</td>
            <td data-label="Referencia">${m.mbarefext || ""}</td>
            <td data-label="Tipo">${m.tmodescri || m.mbatipo}</td>
            <td data-label="Concepto">${m.mbaconcepto || ""}</td>
            <td data-label="Origen">${m.origendesc || "—"}</td>
            <td data-label="Importe" class="text-end" style="color:${anulado ? "#888" : color};font-weight:600;">${signo} ${fmt(m.mbaimporte)}</td>
            <td data-label="Estado">${anulado ? "ANULADO" : "Vigente"}</td>
            <td data-label="Acciones"><div class="action-buttons">${accionesMov(m, anulado)}</div></td>`;
        tbody.appendChild(fila);
    });
    tbody.querySelectorAll("[data-ver]").forEach((b) => b.addEventListener("click", () => verMov(b.dataset.ver)));
    tbody.querySelectorAll("[data-editar]").forEach((b) => b.addEventListener("click", () => editarMov(b.dataset.editar)));
    tbody.querySelectorAll("[data-eliminar]").forEach((b) => b.addEventListener("click", () => eliminarMov(b.dataset.eliminar)));
    hideLoader();
}

function renderPage(pageNumber) {
    const totalPages = Math.max(1, Math.ceil(s.total / ROWS_PER_PAGE));
    s.page = Math.min(Math.max(pageNumber, 1), totalPages);
    const idx = (s.page - 1) % PAGES_PER_BATCH;
    const start = idx * ROWS_PER_PAGE;
    $("pageinfo").textContent = `Total registros ${s.total}`;
    renderPag(totalPages);
    renderTable(s.cache.slice(start, start + ROWS_PER_PAGE));
}

async function recargar() {
    if (!cuentaId) { s.cache = []; s.total = 0; renderPage(1); return; }
    await loadBatch(0);
    renderPage(1);
}

/* -------- modal nuevo movimiento -------- */
function movOpen() { $("movModal").classList.add("active"); setTimeout(() => $("mbatipo").focus(), 200); }
function movClose() { $("movModal").classList.remove("active"); }
function movLimpiar() {
    editId = 0;
    $("movTitulo").textContent = "Nuevo Movimiento";
    $("movForm").reset(); dataRequiredClear();
    const hoy = new Date().toISOString().slice(0, 10);
    $("mbafecha").value = hoy;
    $("refextReq").style.display = "none"; $("contraReq").style.display = "none";
    // Formatea el importe según la moneda de la cuenta seleccionada (igual que en Productos → Precios).
    limpiarImportes();
    formatearImportes(monedaActual);
}

// Abre el modal para modificar un movimiento manual (prefill desde la caché de la página).
function editarMov(id) {
    const m = s.cache.find((x) => Number(x.mbaid) === Number(id));
    if (!m) return;
    movLimpiar();
    editId = Number(id);
    $("movTitulo").textContent = "Modificar Movimiento";
    $("mbatipo").value = m.mbatipo || "";
    $("mbafecha").value = m.mbafecha ? String(m.mbafecha).slice(0, 10) : "";
    $("mbaimporte").value = importeFormato(m.mbaimporte || 0, monedaActual);
    $("mbaconcepto").value = m.mbaconcepto || "";
    $("mbarefext").value = m.mbarefext || "";
    $("mbacontrapar").value = m.mbacontrapar || "";
    $("mbacontraruc").value = m.mbacontraruc || "";
    $("mbaobserva").value = m.mbaobserva || "";
    actualizarHints();
    movOpen();
}
function actualizarHints() {
    const t = tiposMap[$("mbatipo").value];
    $("refextReq").style.display = t && t.tmorefext ? "" : "none";
    $("contraReq").style.display = t && t.tmobenefic ? "" : "none";
}
function movData() {
    return {
        mbacbaid: cuentaId, mbatipo: $("mbatipo").value,
        mbafecha: $("mbafecha").value || null, mbaimporte: quitarFormato($("mbaimporte").value, monedaActual) || 0,
        mbaconcepto: $("mbaconcepto").value.trim(),
        mbarefext: $("mbarefext").value.trim() || null, mbacontrapar: $("mbacontrapar").value.trim() || null,
        mbacontraruc: $("mbacontraruc").value.trim() || null, mbaobserva: $("mbaobserva").value.trim() || null
    };
}
async function movGuardar() {
    if (!validarCampos($("movForm"))) return;
    const t = tiposMap[$("mbatipo").value];
    if (t && t.tmorefext && !$("mbarefext").value.trim()) { showWarningToast("Falta referencia", "Este tipo exige la referencia externa del banco.", 3000); return; }
    if (t && t.tmobenefic && !$("mbacontrapar").value.trim()) { showWarningToast("Falta contraparte", "Este tipo exige identificar la contraparte.", 3000); return; }
    try {
        const r = editId > 0
            ? await putData(actualizarMovimiento, { ...movData(), mbaid: editId }, "Movimiento")
            : await postData(registrarMovimiento, movData(), "Movimiento");
        if (r.success) {
            const editando = editId > 0;
            movClose(); movLimpiar();
            await Promise.all([recargar(), cargarSaldo()]);
            showSuccessToast(editando ? "Modificado" : "Registrado",
                editando ? "Movimiento modificado con éxito" : "Movimiento registrado con éxito", 2000);
        }
    } catch (e) { console.error(e); }
}

// Elimina un movimiento manual (el backend rechaza si está conciliado).
function eliminarMov(id) {
    confirmDelete({
        texto: "¿Eliminar este movimiento manual? Esta acción no se puede deshacer.",
        onEliminar: async () => {
            const r = await deleteData(`${eliminarMovimiento}?id=${id}`, "Movimiento");
            if (r.success) { await Promise.all([recargar(), cargarSaldo()]); showSuccessToast("Eliminado", "Movimiento eliminado", 2000); }
        }
    });
}

/* -------- modal ver (detalle solo lectura) -------- */
function verClose() { $("verModal").classList.remove("active"); }
function verMov(id) {
    const m = s.cache.find((x) => Number(x.mbaid) === Number(id));
    if (!m) return;
    const anulado = m.mbaestado === "ANULADO";
    const signo = m.tmosigno === 1 ? "+" : "−";
    const filas = [
        ["Nº", m.mbanumero],
        ["Fecha", m.mbafecha ? formatearFecha(m.mbafecha) : ""],
        ["Tipo", m.tmodescri || m.mbatipo || ""],
        ["Importe", `${signo} ${fmt(m.mbaimporte)} ${monedaActual}`],
        ["Concepto", m.mbaconcepto || "—"],
        ["Referencia", m.mbarefext || "—"],
        ["Contraparte", m.mbacontrapar || "—"],
        ["RUC contraparte", m.mbacontraruc || "—"],
        ["Observaciones", m.mbaobserva || "—"],
        ["Origen", m.origendesc || "—"],
        ["Generado por", ORIGEN_UI[m.mbaorigen] || m.mbaorigen || "Manual"],
        ["Estado", anulado ? "Anulado" : "Vigente"]
    ];
    if (anulado) {
        filas.push(["Motivo anulación", m.mbamotanul || "—"]);
        filas.push(["Fecha anulación", m.mbafecanul ? formatearFecha(m.mbafecanul) : ""]);
    }
    $("verBody").innerHTML = filas.map(([k, v]) =>
        `<div style="display:flex;justify-content:space-between;gap:14px;padding:7px 0;border-bottom:1px solid #f1f1f1;">
            <span style="color:#6c757d;">${k}</span>
            <span style="font-weight:600;text-align:right;">${v}</span>
        </div>`).join("");
    $("verModal").classList.add("active");
}

async function init() {
    // Enganchamos los listeners PRIMERO: así los botones responden aunque la carga de datos falle.
    $("cuentaSel").addEventListener("change", async () => {
        const opt = $("cuentaSel").selectedOptions[0];
        cuentaId = Number($("cuentaSel").value || 0);
        monedaActual = opt ? (opt.dataset.moneda || "PYG") : "PYG";
        showLoader();
        try {
            await Promise.all([cargarSaldo(), recargar()]);
        } catch (e) {
            console.error(e);
        } finally {
            hideLoader();
        }
    });
    $("searchInput").addEventListener("input", () => void recargar());
    $("btnNuevo").addEventListener("click", () => {
        if (!cuentaId) { showWarningToast("Seleccioná una cuenta", "Elegí primero la cuenta para registrar el movimiento.", 3000); return; }
        movLimpiar(); movOpen();
    });
    $("mbatipo").addEventListener("change", actualizarHints);
    $("movClose").addEventListener("click", movClose);
    $("movCancel").addEventListener("click", movClose);
    $("movGuardar").addEventListener("click", () => void movGuardar());
    $("verClose").addEventListener("click", verClose);
    $("verCerrar").addEventListener("click", verClose);

    $("movPrimero").addEventListener("click", async () => { if (s.batch !== 0) await loadBatch(0); renderPage(1); });
    $("movAnterior").addEventListener("click", async () => { if (s.page > 1) { const nb = Math.floor((s.page - 2) / PAGES_PER_BATCH); if (nb !== s.batch) await loadBatch(nb); renderPage(s.page - 1); } });
    $("movSiguiente").addEventListener("click", async () => { const tp = Math.ceil(s.total / ROWS_PER_PAGE); if (s.page < tp) { const nb = Math.floor(s.page / PAGES_PER_BATCH); if (nb !== s.batch) await loadBatch(nb); renderPage(s.page + 1); } });
    $("movUltimo").addEventListener("click", async () => { const tp = Math.ceil(s.total / ROWS_PER_PAGE); const lb = Math.floor((tp - 1) / PAGES_PER_BATCH); if (lb !== s.batch) await loadBatch(lb); renderPage(tp); });

    window.addEventListener("click", (event) => {
        if (event.target === $("movModal")) movClose();
        if (event.target === $("verModal")) verClose();
    });

    renderPage(1); // estado inicial: pide seleccionar cuenta

    // Carga de datos al final: si falla (p. ej. api sin reiniciar), los botones ya están activos.
    try {
        await Promise.all([cargarCuentas(), cargarTipos()]);
    } catch (e) {
        console.error("Error cargando cuentas/tipos:", e);
    }
}

void init();
