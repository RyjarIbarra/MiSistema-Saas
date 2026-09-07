import { reporteBancoLibroMovimientoPdf, listCuentaBancaria } from "../../../js/apiEndpoints.js";
import { postBinaryData, postData } from "../../../js/apiService.js";
import { cleanupLoader, hideLoader, showLoader } from "../../../js/loader.js";
import { showWarningToast } from "../../../js/toast.js";

const $ = (id) => document.getElementById(id);
const COMBO_FILTER = { texto: "", limit: 1000, offset: 0 };

const REPORTES_BANCOS = {
    libro_movimiento: {
        titulo: "Libro de Movimientos",
        empty: "Elegí una cuenta y presioná Generar para ver su libro de movimientos.",
        endpoint: reporteBancoLibroMovimientoPdf,
        filename: "libro_movimientos.pdf"
    }
};

let reporteBancosUrlActual = null;
let reporteSeleccionadoActual = null;

cleanupLoader();

async function cargarCuentas() {
    const r = await postData(listCuentaBancaria, COMBO_FILTER, "Cuenta bancaria");
    const cuentas = (r.objectsList || []).filter((c) => c.cbaactivo !== false);
    $("reporteCuenta").innerHTML = '<option value="">Seleccionar cuenta...</option>' +
        cuentas.map((c) => `<option value="${c.cbaid}">${c.cbaalias} (${c.bannombre || ""} · ${c.cbamoneda})</option>`).join("");
}

function limpiarUrlReporteBancos() {
    if (reporteBancosUrlActual) {
        URL.revokeObjectURL(reporteBancosUrlActual);
        reporteBancosUrlActual = null;
    }
}

function limpiarVistaPrevia() {
    $("visorReporteBancos").src = "";
    $("bancoReporteEmpty").style.display = "";
    limpiarUrlReporteBancos();
}

function limpiarFiltros() {
    $("reporteCuenta").value = "";
    $("reporteNuevaVentana").checked = false;
    $("reporteFechaDesde").value = "";
    $("reporteFechaHasta").value = "";
    limpiarVistaPrevia();
}

function setParametrosOcultos(ocultar) {
    const layout = document.querySelector(".reportes-layout");
    const boton = $("btnToggleParametrosBancos");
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
    const reporte = REPORTES_BANCOS[reporteId];
    if (!reporte) return;
    reporteSeleccionadoActual = reporteId;
    setParametrosOcultos(false);
    $("reportesDetalleTitulo").textContent = reporte.titulo;
    $("reportesEmptyTexto").textContent = reporte.empty;
    $("reportesCatalogo").classList.add("d-none");
    $("reportesDetalle").classList.remove("d-none");
    limpiarFiltros();
}

async function generarReporteBancos() {
    const reporte = REPORTES_BANCOS[reporteSeleccionadoActual];
    if (!reporte) {
        showWarningToast("Selecciona un reporte", "Primero elegí el tipo de reporte que deseas visualizar.", 2500);
        return;
    }
    const cbaid = Number($("reporteCuenta").value || 0);
    if (!cbaid) {
        showWarningToast("Falta la cuenta", "Elegí la cuenta bancaria para generar el libro de movimientos.", 2500);
        $("reporteCuenta").focus();
        return;
    }
    const fechaDesde = $("reporteFechaDesde").value;
    const fechaHasta = $("reporteFechaHasta").value;
    if (fechaDesde && fechaHasta && fechaDesde > fechaHasta) {
        showWarningToast("Rango inválido", "La fecha desde no puede ser mayor que la fecha hasta.", 2500);
        $("reporteFechaHasta").focus();
        return;
    }

    const payload = { cbaid, fechaDesde: fechaDesde || null, fechaHasta: fechaHasta || null };

    try {
        showLoader();
        const { blob } = await postBinaryData(reporte.endpoint, payload, reporte.filename, "Reporte de bancos");
        limpiarUrlReporteBancos();
        reporteBancosUrlActual = URL.createObjectURL(blob);
        $("visorReporteBancos").src = reporteBancosUrlActual;
        $("bancoReporteEmpty").style.display = "none";
        if ($("reporteNuevaVentana").checked) {
            window.open(reporteBancosUrlActual, "_blank");
        }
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

    $("btnVolverReportesBancos").addEventListener("click", mostrarCatalogoReportes);
    $("btnDescargarExcelBancos").addEventListener("click", () => {
        showWarningToast("Excel pendiente", "El PDF ya está conectado. El botón de Excel queda preparado hasta que exista su endpoint.", 3000);
    });
    $("btnToggleParametrosBancos").addEventListener("click", () => {
        const oculto = document.querySelector(".reportes-layout").classList.contains("reportes-params-ocultos");
        setParametrosOcultos(!oculto);
    });
    $("btnGenerarReporteBancos").addEventListener("click", () => void generarReporteBancos());

    window.addEventListener("beforeunload", limpiarUrlReporteBancos);
    mostrarCatalogoReportes();

    cargarCuentas().catch((e) => console.error("Error cargando cuentas:", e));
}

init();
