import { listPedido, eliminarPedido } from "../../../js/apiEndpoints.js";
import { postData, deleteData } from "../../../js/apiService.js";
import { confirmDelete } from "../../../js/confirm.js";
import { cleanupLoader, hideLoader, showLoader } from "../../../js/loader.js";
import { showSuccessToast } from "../../../js/toast.js";
import { calcularFilasVisibles, Enter, ICON_VER, ICON_EDITAR, ICON_COBRAR, ICON_ELIMINAR, formatearFecha, importeFormato } from "../../../js/utilidades.js";

const $ = (id) => document.getElementById(id);

Enter();
cleanupLoader();

const ROWS_PER_PAGE = calcularFilasVisibles() || 8;
const PAGES_PER_BATCH = 10;
const RECORDS_PER_BATCH = ROWS_PER_PAGE * PAGES_PER_BATCH;
const ESTADOS = { PENDIENTE: "Pendiente", FACTURADO: "Facturado", ANULADO: "Anulado" };

const s = { page: 1, batch: 0, cache: [], total: 0 };

async function loadBatch(b) {
    const r = await postData(listPedido, { estado: $("filtroEstado").value, texto: $("searchInput").value.trim(), limit: RECORDS_PER_BATCH, offset: b * RECORDS_PER_BATCH }, "Pedido");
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
    const tb = $("tablaPedidos"); tb.innerHTML = "";
    if (data.length === 0) { hideLoader(); tb.innerHTML = `<tr><td colspan="7"><div class="empty-state"><i class="fa-solid fa-clipboard-list"></i><h3>Sin pedidos</h3><p>Cargá el primer pedido de venta.</p></div></td></tr>`; return; }
    data.forEach((p) => {
        const tr = document.createElement("tr"); tr.classList.add("sm");
        tr.innerHTML = `
            <td>${p.pednumero}/${p.pedejercicio}</td>
            <td>${p.pedfecha ? formatearFecha(p.pedfecha) : ""}</td>
            <td>${p.pedlirazon || ""}</td>
            <td>${p.docnrocompleto || "—"}</td>
            <td class="text-end" style="font-weight:600;">${importeFormato(p.pedtotal, p.pedmoneda || "PYG")} ${p.pedmoneda || ""}</td>
            <td>${ESTADOS[p.pedestado] || p.pedestado}</td>
            <td data-label="Acciones"><div class="action-buttons">
                ${p.pedestado === "PENDIENTE"
                    ? `<button class="btn-icon" data-editar="${p.pedid}" title="Modificar">${ICON_EDITAR}</button>
                       <button class="btn-icon" data-facturar="${p.pedid}" title="Facturar" style="color:#16a34a;">${ICON_COBRAR}</button>
                       <button class="btn-icon" data-eliminar="${p.pedid}" title="Eliminar" style="color:#dc2626;">${ICON_ELIMINAR}</button>`
                    : `<button class="btn-icon" data-ver="${p.pedid}" title="Ver">${ICON_VER}</button>`}
            </div></td>`;
        tb.appendChild(tr);
    });
    tb.querySelectorAll("[data-ver], [data-editar]").forEach((b) => b.addEventListener("click", () => { window.location.href = `./nuevopedido.html?id=${b.dataset.ver ?? b.dataset.editar}`; }));
    tb.querySelectorAll("[data-facturar]").forEach((b) => b.addEventListener("click", () => {
        const query = `?pedido=${b.dataset.facturar}`;
        // Navega a la opción "Nueva Factura" (5F2V8A2) desde el menú, para que quede marcada como
        // activa en el sidebar; si no hay menú padre (página abierta directa), navega el iframe.
        if (window.parent?.MenuNav?.loadViewByKey("5F2V8A2", query)) return;
        window.location.href = `../venta/venta.html${query}`;
    }));
    tb.querySelectorAll("[data-eliminar]").forEach((b) => b.addEventListener("click", () => {
        confirmDelete({ texto: "¿Eliminar este pedido? Esta acción no se puede deshacer.", onEliminar: async () => {
            const r = await deleteData(`${eliminarPedido}?id=${b.dataset.eliminar}`, "Pedido");
            if (r.success) { showSuccessToast("Eliminado", "Pedido eliminado", 2000); await recargar(); }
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
    $("btnNueva").addEventListener("click", () => { window.location.href = "./nuevopedido.html"; });
    $("cPrimero").addEventListener("click", async () => { if (s.batch !== 0) await loadBatch(0); renderPage(1); });
    $("cAnterior").addEventListener("click", async () => { if (s.page > 1) { const nb = Math.floor((s.page - 2) / PAGES_PER_BATCH); if (nb !== s.batch) await loadBatch(nb); renderPage(s.page - 1); } });
    $("cSiguiente").addEventListener("click", async () => { const tp = Math.ceil(s.total / ROWS_PER_PAGE); if (s.page < tp) { const nb = Math.floor(s.page / PAGES_PER_BATCH); if (nb !== s.batch) await loadBatch(nb); renderPage(s.page + 1); } });
    $("cUltimo").addEventListener("click", async () => { const tp = Math.ceil(s.total / ROWS_PER_PAGE); const lb = Math.floor((tp - 1) / PAGES_PER_BATCH); if (lb !== s.batch) await loadBatch(lb); renderPage(tp); });

    showLoader();
    try { await recargar(); } catch (e) { console.error(e); hideLoader(); }
}

void init();
