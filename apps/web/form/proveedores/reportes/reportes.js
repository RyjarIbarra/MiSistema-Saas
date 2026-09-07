import { reporteProveedorEstadoCuentaPdf } from "../../../js/apiEndpoints.js";
import { postBinaryData } from "../../../js/apiService.js";
import { cleanupLoader, hideLoader, showLoader } from "../../../js/loader.js";
import { showWarningToast } from "../../../js/toast.js";
import ModalProveedor from "../../componente/ModalProveedor.js";

const $ = (id) => document.getElementById(id);

const REPORTES_PROVEEDORES = {
    estado_cuenta: {
        titulo: "Estado de Cuenta",
        empty: "Presiona Generar para ver el estado de cuenta (elegí un proveedor o dejalo vacío para todos).",
        endpoint: reporteProveedorEstadoCuentaPdf,
        filename: "estado_cuenta_proveedores.pdf"
    }
};

let reporteUrlActual = null;
let reporteSeleccionadoActual = null;
let proveedorSeleccionadoId = 0;

const modalProveedor = new ModalProveedor({
    onSelect: (p) => { proveedorSeleccionadoId = p.id || 0; $("reporteProveedorNombre").value = p.nombre || ""; }
});

cleanupLoader();

function limpiarUrl() {
    if (reporteUrlActual) { URL.revokeObjectURL(reporteUrlActual); reporteUrlActual = null; }
}
function limpiarVistaPrevia() {
    $("visorReporteProveedores").src = "";
    $("proveedorReporteEmpty").style.display = "";
    limpiarUrl();
}
function limpiarFiltros() {
    proveedorSeleccionadoId = 0;
    $("reporteProveedorNombre").value = "";
    $("reporteSoloPendientes").checked = false;
    $("reporteNuevaVentana").checked = false;
    $("reporteFechaDesde").value = "";
    $("reporteFechaHasta").value = "";
    limpiarVistaPrevia();
}
function setParametrosOcultos(ocultar) {
    const layout = document.querySelector(".reportes-layout");
    const boton = $("btnToggleParametrosProveedores");
    if (!layout || !boton) return;
    layout.classList.toggle("reportes-params-ocultos", ocultar);
    const icono = boton.querySelector("i");
    if (icono) icono.className = ocultar ? "fa-solid fa-compress" : "fa-solid fa-expand";
    boton.title = ocultar ? "Mostrar parámetros" : "Ocultar parámetros";
}
function mostrarCatalogoReportes() {
    $("reportesCatalogo").classList.remove("d-none");
    $("reportesDetalle").classList.add("d-none");
    reporteSeleccionadoActual = null;
    limpiarFiltros();
}
function mostrarDetalleReporte(reporteId) {
    const reporte = REPORTES_PROVEEDORES[reporteId];
    if (!reporte) return;
    reporteSeleccionadoActual = reporteId;
    setParametrosOcultos(false);
    $("reportesDetalleTitulo").textContent = reporte.titulo;
    $("reportesEmptyTexto").textContent = reporte.empty;
    $("reportesCatalogo").classList.add("d-none");
    $("reportesDetalle").classList.remove("d-none");
    limpiarFiltros();
}
function construirPayload() {
    return {
        prvid: proveedorSeleccionadoId || null,
        soloPendientes: $("reporteSoloPendientes").checked ? true : null,
        fechaDesde: $("reporteFechaDesde").value || null,
        fechaHasta: $("reporteFechaHasta").value || null
    };
}
async function generarReporte() {
    const reporte = REPORTES_PROVEEDORES[reporteSeleccionadoActual];
    if (!reporte) {
        showWarningToast("Selecciona un reporte", "Primero elegí el tipo de reporte que deseas visualizar.", 2500);
        return;
    }
    const fechaDesde = $("reporteFechaDesde").value;
    const fechaHasta = $("reporteFechaHasta").value;
    if (fechaDesde && fechaHasta && fechaDesde > fechaHasta) {
        showWarningToast("Rango inválido", "La fecha desde no puede ser mayor que la fecha hasta.", 2500);
        $("reporteFechaHasta").focus();
        return;
    }
    try {
        showLoader();
        const { blob } = await postBinaryData(reporte.endpoint, construirPayload(), reporte.filename, "Reporte de proveedores");
        limpiarUrl();
        reporteUrlActual = URL.createObjectURL(blob);
        $("visorReporteProveedores").src = reporteUrlActual;
        $("proveedorReporteEmpty").style.display = "none";
        if ($("reporteNuevaVentana").checked) window.open(reporteUrlActual, "_blank");
    } catch (error) {
        console.error(error);
    } finally {
        hideLoader();
    }
}

function init() {
    document.querySelectorAll("[data-reporte]").forEach((button) => {
        button.addEventListener("click", () => mostrarDetalleReporte(button.dataset.reporte));
    });
    $("btnVolverReportesProveedores").addEventListener("click", mostrarCatalogoReportes);
    $("btnDescargarExcelProveedores").addEventListener("click", () => {
        showWarningToast("Excel pendiente", "El PDF ya está conectado. El botón de Excel queda preparado hasta que exista su endpoint.", 3000);
    });
    $("btnBuscarProveedorReporte").addEventListener("click", () => {
        modalProveedor.abrir({ query: "", onSelect: (p) => { proveedorSeleccionadoId = p.id || 0; $("reporteProveedorNombre").value = p.nombre || ""; } });
    });
    $("btnToggleParametrosProveedores").addEventListener("click", () => {
        const oculto = document.querySelector(".reportes-layout").classList.contains("reportes-params-ocultos");
        setParametrosOcultos(!oculto);
    });
    $("btnGenerarReporteProveedores").addEventListener("click", () => void generarReporte());

    window.addEventListener("beforeunload", limpiarUrl);
    mostrarCatalogoReportes();
}

init();
