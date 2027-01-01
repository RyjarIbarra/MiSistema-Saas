import { listAudit } from "../../../js/apiEndpoints.js";
import { postData } from "../../../js/apiService.js";
import { calcularFilasVisibles } from "../../../js/utilidades.js";

const $ = (id) => document.getElementById(id);

let historial = [];       // todo lo traído del backend
let filtrado = [];        // resultado de aplicar los filtros
let currentPage = 1;
const ROWS_PER_PAGE = Math.max(calcularFilasVisibles(), 8);

function formatearFechaHora(fechaIso) {
    if (!fechaIso) return "";
    const fecha = new Date(fechaIso);
    return fecha.toLocaleString("es-PY", {
        day: "2-digit", month: "2-digit", year: "numeric", hour: "2-digit", minute: "2-digit"
    });
}

function cargarFiltros(data) {
    const usuario = $("histUsuario").value;
    const modulo = $("histModulo").value;
    const usuarios = [...new Set(data.map((item) => item.usuario).filter(Boolean))].sort();
    const modulos = [...new Set(data.map((item) => item.modulo).filter(Boolean))].sort();

    $("histUsuario").innerHTML = '<option value="">Todos los usuarios</option>' +
        usuarios.map((u) => `<option value="${u}">${u}</option>`).join("");
    $("histModulo").innerHTML = '<option value="">Todos los modulos</option>' +
        modulos.map((m) => `<option value="${m}">${m}</option>`).join("");

    $("histUsuario").value = usuario;
    $("histModulo").value = modulo;
}

// Recalcula el conjunto filtrado y vuelve a la página 1.
function aplicarFiltros() {
    const usuario = $("histUsuario").value;
    const fecha = $("histFecha").value;
    const modulo = $("histModulo").value;
    const texto = ($("textoBuscar").value || "").trim().toLowerCase();

    filtrado = historial.filter((item) => {
        const mismaFecha = !fecha || (item.fecha || "").slice(0, 10) === fecha;
        const mismoUsuario = !usuario || item.usuario === usuario;
        const mismoModulo = !modulo || item.modulo === modulo;
        const coincideTexto = !texto ||
            `${item.usuario || ""} ${item.accion || ""} ${item.descripcion || ""}`.toLowerCase().includes(texto);
        return mismaFecha && mismoUsuario && mismoModulo && coincideTexto;
    });
    renderPage(1);
}

function renderPage(page) {
    const totalPages = Math.max(1, Math.ceil(filtrado.length / ROWS_PER_PAGE));
    currentPage = Math.min(Math.max(page, 1), totalPages);

    const start = (currentPage - 1) * ROWS_PER_PAGE;
    const pageItems = filtrado.slice(start, start + ROWS_PER_PAGE);
    const tbody = $("historialTableBody");
    tbody.innerHTML = "";

    $("pageinfo").textContent = `Total registros ${filtrado.length}`;

    if (filtrado.length === 0) {
        tbody.innerHTML = `
            <tr>
                <td colspan="5">
                    <div class="empty-state">
                        <i class="fa-solid fa-clock-rotate-left"></i>
                        <h3>No se encontraron movimientos</h3>
                        <p>Prueba con otros filtros o realiza nuevas operaciones en el sistema.</p>
                    </div>
                </td>
            </tr>
        `;
        renderPaginationControls(1);
        return;
    }

    pageItems.forEach((item) => {
        const row = document.createElement("tr");
        row.classList.add("sm");
        row.innerHTML = `
            <td data-label="Fecha">${formatearFechaHora(item.fecha)}</td>
            <td data-label="Usuario">${item.usuario || ""}</td>
            <td data-label="Modulo">${item.modulo || ""}</td>
            <td data-label="Operacion">${item.accion || ""}</td>
            <td data-label="Detalle">${item.descripcion || ""}</td>
        `;
        tbody.appendChild(row);
    });

    renderPaginationControls(totalPages);
}

function renderPaginationControls(totalPages) {
    const cont = $("histPaginationPages");
    cont.innerHTML = "";
    const items = [];
    const safe = Math.max(1, totalPages);

    if (safe <= 4) { for (let p = 1; p <= safe; p += 1) items.push(p); }
    else if (currentPage <= 2) items.push(1, 2, 3, "ellipsis", safe);
    else if (currentPage >= safe - 1) items.push(1, "ellipsis", safe - 2, safe - 1, safe);
    else items.push(currentPage - 1, currentPage, currentPage + 1, "ellipsis", safe);

    items.forEach((it) => {
        const b = document.createElement("button");
        b.type = "button";
        if (it === "ellipsis") {
            b.className = "pagination-ellipsis no-cursor";
            b.disabled = true;
            b.textContent = "...";
            cont.appendChild(b);
            return;
        }
        b.textContent = String(it);
        if (Number(it) === currentPage) b.classList.add("active", "no-cursor");
        else b.addEventListener("click", () => renderPage(Number(it)));
        cont.appendChild(b);
    });

    $("histPrimero").disabled = currentPage <= 1;
    $("histAnterior").disabled = currentPage <= 1;
    $("histSiguiente").disabled = currentPage >= safe;
    $("histUltimo").disabled = currentPage >= safe;
}

async function cargarHistorial() {
    try {
        const r = await postData(listAudit, { texto: "", limit: 0, offset: 0 }, "Historial");
        historial = r.success ? (r.objectsList || []) : [];
    } catch (e) {
        console.error("Error cargando el historial:", e);
        historial = [];
    }
    cargarFiltros(historial);
    aplicarFiltros();
}

function init() {
    ["histUsuario", "histFecha", "histModulo"].forEach((id) => {
        $(id).addEventListener("change", aplicarFiltros);
    });
    $("textoBuscar").addEventListener("input", aplicarFiltros);

    $("histPrimero").addEventListener("click", () => renderPage(1));
    $("histAnterior").addEventListener("click", () => renderPage(currentPage - 1));
    $("histSiguiente").addEventListener("click", () => renderPage(currentPage + 1));
    $("histUltimo").addEventListener("click", () => renderPage(Math.ceil(filtrado.length / ROWS_PER_PAGE)));

    void cargarHistorial();
}

init();
