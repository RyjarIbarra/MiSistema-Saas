import { reporteClientePdf, reporteClienteEstadoCuentaPdf } from "../../../js/apiEndpoints.js";
import { postBinaryData } from "../../../js/apiService.js";
import { cleanupLoader, hideLoader, showLoader } from "../../../js/loader.js";
import { showWarningToast } from "../../../js/toast.js";
import ModalCliente from "../../componente/ModalCliente.js";

const $ = (id) => document.getElementById(id);

const REPORTES_CLIENTES = {
    clientes_pdf: {
        titulo: "Listado de Clientes",
        ayuda: "Si dejas las fechas vacías, el reporte incluirá todos los clientes.",
        empty: "Presiona Generar para visualizar el listado de clientes.",
        endpoint: reporteClientePdf,
        filename: "reporte_clientes.pdf",
        tipo: "listado",
        filtros: { cliente: false, soloPendientes: false, fechas: true },
        fechasLabel: { desde: "Fecha Desde", hasta: "Fecha Hasta" }
    },
    estado_cuenta: {
        titulo: "Estado de Cuenta",
        ayuda: "Dejá el cliente vacío para incluir a todos (el reporte corta por cliente). Filtrá por vencimiento o solo pendientes si querés.",
        empty: "Presiona Generar para ver el estado de cuenta (elegí un cliente o dejalo vacío para todos).",
        endpoint: reporteClienteEstadoCuentaPdf,
        filename: "estado_cuenta.pdf",
        tipo: "estado_cuenta",
        filtros: { cliente: true, soloPendientes: true, fechas: true },
        fechasLabel: { desde: "Vencimiento desde", hasta: "Vencimiento hasta" }
    }
};

let reporteClientesUrlActual = null;
let reporteSeleccionadoActual = null;
let clienteSeleccionadoId = 0;

const modalCliente = new ModalCliente({
    onSelect: (c) => {
        clienteSeleccionadoId = c.id || 0;
        $("reporteClienteNombre").value = c.nombre || "";
    }
});

cleanupLoader();

function limpiarUrlReporteClientes() {
    if (reporteClientesUrlActual) {
        URL.revokeObjectURL(reporteClientesUrlActual);
        reporteClientesUrlActual = null;
    }
}

function limpiarVistaPrevia() {
    $("visorReporteClientes").src = "";
    $("clienteReporteEmpty").style.display = "";
    limpiarUrlReporteClientes();
}

function limpiarFiltros() {
    clienteSeleccionadoId = 0;
    $("reporteClienteNombre").value = "";
    $("reporteSoloPendientes").checked = false;
    $("reporteNuevaVentana").checked = false;
    $("reporteFechaDesde").value = "";
    $("reporteFechaHasta").value = "";
    limpiarVistaPrevia();
}

function toggleFiltro(id, visible) {
    $(id).classList.toggle("d-none", !visible);
}

function setParametrosOcultos(ocultar) {
    const layout = document.querySelector(".reportes-layout");
    const boton = $("btnToggleParametrosClientes");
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
    const reporte = REPORTES_CLIENTES[reporteId];
    if (!reporte) return;

    reporteSeleccionadoActual = reporteId;
    setParametrosOcultos(false);
    $("reportesDetalleTitulo").textContent = reporte.titulo;
    $("reportesEmptyTexto").textContent = reporte.empty;
    toggleFiltro("filtroClienteWrap", reporte.filtros.cliente);
    toggleFiltro("filtroSoloPendientesWrap", reporte.filtros.soloPendientes);
    toggleFiltro("filtroFechasWrap", reporte.filtros.fechas);
    $("labelFechaDesde").textContent = reporte.fechasLabel.desde;
    $("labelFechaHasta").textContent = reporte.fechasLabel.hasta;
    $("reportesCatalogo").classList.add("d-none");
    $("reportesDetalle").classList.remove("d-none");
    limpiarFiltros();
}

function construirPayload(reporte) {
    if (reporte.tipo === "estado_cuenta") {
        return {
            cliid: clienteSeleccionadoId || null,
            soloPendientes: $("reporteSoloPendientes").checked ? true : null,
            fechaDesde: $("reporteFechaDesde").value || null,
            fechaHasta: $("reporteFechaHasta").value || null
        };
    }
    return {
        fechaDesde: $("reporteFechaDesde").value || null,
        fechaHasta: $("reporteFechaHasta").value || null
    };
}

async function generarReporteClientes() {
    const reporte = REPORTES_CLIENTES[reporteSeleccionadoActual];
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
        const { blob } = await postBinaryData(reporte.endpoint, construirPayload(reporte), reporte.filename, "Reporte de clientes");
        limpiarUrlReporteClientes();
        reporteClientesUrlActual = URL.createObjectURL(blob);
        $("visorReporteClientes").src = reporteClientesUrlActual;
        $("clienteReporteEmpty").style.display = "none";
        if ($("reporteNuevaVentana").checked) {
            window.open(reporteClientesUrlActual, "_blank");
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

    $("btnVolverReportesClientes").addEventListener("click", mostrarCatalogoReportes);
    $("btnDescargarExcelClientes").addEventListener("click", () => {
        showWarningToast("Excel pendiente", "El PDF ya está conectado. El botón de Excel queda preparado hasta que exista su endpoint.", 3000);
    });
    $("btnBuscarClienteReporte").addEventListener("click", () => {
        modalCliente.abrir({ query: "", onSelect: (c) => { clienteSeleccionadoId = c.id || 0; $("reporteClienteNombre").value = c.nombre || ""; } });
    });
    $("btnToggleParametrosClientes").addEventListener("click", () => {
        const oculto = document.querySelector(".reportes-layout").classList.contains("reportes-params-ocultos");
        setParametrosOcultos(!oculto);
    });
    $("btnGenerarReporteClientes").addEventListener("click", () => void generarReporteClientes());

    window.addEventListener("beforeunload", limpiarUrlReporteClientes);
    mostrarCatalogoReportes();
}

init();
