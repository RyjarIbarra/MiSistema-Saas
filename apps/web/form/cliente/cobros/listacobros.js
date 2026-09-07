import { listRecibo, eliminarRecibo } from "../../../js/apiEndpoints.js";
import { postData, deleteData } from "../../../js/apiService.js";
import { confirmDelete } from "../../../js/confirm.js";
import { cleanupLoader, hideLoader, showLoader } from "../../../js/loader.js";
import { showSuccessToast } from "../../../js/toast.js";
import { calcularFilasVisibles, Enter, ICON_VER, ICON_EDITAR, ICON_ELIMINAR, formatearFecha, importeFormato } from "../../../js/utilidades.js";

const $ = (id) => document.getElementById(id);

Enter();
cleanupLoader();

const ROWS_PER_PAGE = calcularFilasVisibles() || 8;
const PAGES_PER_BATCH = 10;
const RECORDS_PER_BATCH = ROWS_PER_PAGE * PAGES_PER_BATCH;
const ESTADOS = { EMITIDO: "Emitido", ANULADO: "Anulado" };
const FORMAS = { EFECTIVO: "Efectivo", CHEQUE: "Cheque", TRANSFERENCIA: "Transferencia" };

// Etiqueta de forma de pago: si es MIXTO, muestra la combinación real (ej. "Transferencia/Cheque")
// a partir de recformasdet (formas distintas del recibo, separadas por coma).
function formaPagoLabel(r) {
    if (r.recformapago === "MIXTO" && r.recformasdet) {
        return r.recformasdet.split(",").map((f) => FORMAS[f] || f).join("/");
    }
    return FORMAS[r.recformapago] || r.recformapago || "";
}

const s = { page: 1, batch: 0, cache: [], total: 0 };

async function loadBatch(b) {
    const r = await postData(listRecibo, { estado: $("filtroEstado").value, texto: $("searchInput").value.trim(), limit: RECORDS_PER_BATCH, offset: b * RECORDS_PER_BATCH }, "Recibo");
    if (r.success) { s.batch = b; s.cache = r.objectsList || []; s.total = r.totalRecords || 0; }
}
function renderPag(tp) {
    const cont = $("cPages"); cont.innerHTML = ""; const items = []; const safe = Math.max(1, tp);
    if (safe <= 4) { for (let p = 1; p <= safe; p++) items.push(p); }
    else if (s.page <= 2) items.push(1, 2, 3, "e", safe);
    else if (s.page >= safe - 1) items.push(1, "e", safe - 2, safe - 1, safe);
    else items.push(s.page - 1, s.page, s.page + 1, "e", safe);
    items.forEach((it) => {
        const b = document.createElement("button"); b.type = "button";
        if (it === "e") { b.className = "pagination-ellipsis no-cursor"; b.disabled = true; b.textContent = "..."; cont.appendChild(b); return; }
        b.textContent = String(it);
        if (Number(it) === s.page) b.classList.add("active", "no-cursor");
        else b.addEventListener("click", async () => { const t = Number(it); const nb = Math.floor((t - 1) / PAGES_PER_BATCH); if (nb !== s.batch) await loadBatch(nb); renderPage(t); });
        cont.appendChild(b);
    });
    $("cPrimero").disabled = s.page <= 1; $("cAnterior").disabled = s.page <= 1;
    $("cSiguiente").disabled = s.page >= safe; $("cUltimo").disabled = s.page >= safe;
}
function renderTable(data) {
    const tb = $("tablaCobros"); tb.innerHTML = "";
    if (data.length === 0) { hideLoader(); tb.innerHTML = `<tr><td colspan="7"><div class="empty-state"><i class="fa-solid fa-hand-holding-dollar"></i><h3>Sin cobros</h3><p>Registrá el primer cobro de cuotas.</p></div></td></tr>`; return; }
    data.forEach((r) => {
        const tr = document.createElement("tr"); tr.classList.add("sm");
        tr.innerHTML = `
            <td>${r.recnrocobro || ""}</td>
            <td>${r.recfecha ? formatearFecha(r.recfecha) : ""}</td>
            <td>${r.reclirazon || ""}</td>
            <td>${formaPagoLabel(r)}</td>
            <td class="text-end" style="font-weight:600;">${importeFormato(r.rectotal, r.recmoneda || "PYG")} ${r.recmoneda || ""}</td>
            <td>${ESTADOS[r.recestado] || r.recestado}</td>
            <td data-label="Acciones"><div class="action-buttons">
                <button class="btn-icon" data-ver="${r.recid}" title="Ver">${ICON_VER}</button>
                ${r.recestado === "EMITIDO" ? `<button class="btn-icon" data-editar="${r.recid}" title="Modificar">${ICON_EDITAR}</button>` : ""}
                <button class="btn-icon" data-eliminar="${r.recid}" title="Eliminar" style="color:#dc2626;">${ICON_ELIMINAR}</button>
            </div></td>`;
        tb.appendChild(tr);
    });
    tb.querySelectorAll("[data-ver]").forEach((b) => b.addEventListener("click", () => { window.location.href = `./nuevocobro.html?id=${b.dataset.ver}&ver=1`; }));
    tb.querySelectorAll("[data-editar]").forEach((b) => b.addEventListener("click", () => { window.location.href = `./nuevocobro.html?id=${b.dataset.editar}`; }));
    tb.querySelectorAll("[data-eliminar]").forEach((b) => b.addEventListener("click", () => {
        confirmDelete({ texto: "¿Eliminar este cobro? Si estaba emitido, se devolverá el saldo a las cuotas.", onEliminar: async () => {
            const r = await deleteData(`${eliminarRecibo}?id=${b.dataset.eliminar}`, "Recibo");
            if (r.success) { showSuccessToast("Eliminado", "Cobro eliminado", 2000); await recargar(); }
        } });
    }));
    hideLoader();
}
function renderPage(p) {
    const tp = Math.max(1, Math.ceil(s.total / ROWS_PER_PAGE));
    s.page = Math.min(Math.max(p, 1), tp);
    const idx = (s.page - 1) % PAGES_PER_BATCH, start = idx * ROWS_PER_PAGE;
    $("pageinfo").textContent = `Total registros ${s.total}`;
    renderPag(tp); renderTable(s.cache.slice(start, start + ROWS_PER_PAGE));
}
async function recargar() { await loadBatch(0); renderPage(1); }

async function init() {
    $("filtroEstado").addEventListener("change", () => void recargar());
    $("searchInput").addEventListener("input", () => void recargar());
    $("btnNueva").addEventListener("click", () => { window.location.href = "./nuevocobro.html"; });
    $("cPrimero").addEventListener("click", async () => { if (s.batch !== 0) await loadBatch(0); renderPage(1); });
    $("cAnterior").addEventListener("click", async () => { if (s.page > 1) { const nb = Math.floor((s.page - 2) / PAGES_PER_BATCH); if (nb !== s.batch) await loadBatch(nb); renderPage(s.page - 1); } });
    $("cSiguiente").addEventListener("click", async () => { const tp = Math.ceil(s.total / ROWS_PER_PAGE); if (s.page < tp) { const nb = Math.floor(s.page / PAGES_PER_BATCH); if (nb !== s.batch) await loadBatch(nb); renderPage(s.page + 1); } });
    $("cUltimo").addEventListener("click", async () => { const tp = Math.ceil(s.total / ROWS_PER_PAGE); const lb = Math.floor((tp - 1) / PAGES_PER_BATCH); if (lb !== s.batch) await loadBatch(lb); renderPage(tp); });

    showLoader();
    try { await recargar(); } catch (e) { console.error(e); hideLoader(); }
}

void init();
