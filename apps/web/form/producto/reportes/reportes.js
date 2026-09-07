import {
    getUrlAllMonedas,
    getUrlAllTiposPrecios,
    listDeposito,
    reporteProductoCostosPdf,
    reporteProductoDetallePdf,
    reporteProductoGeneralPdf,
    reporteProductoMargenesPdf,
    reporteProductoMovimientosPdf,
    reporteProductoPreciosPdf,
    reporteProductoStockPdf
} from "../../../js/apiEndpoints.js";
import { getData, postBinaryData, postData } from "../../../js/apiService.js";
import { cleanupLoader, hideLoader, showLoader } from "../../../js/loader.js";
import { showWarningToast } from "../../../js/toast.js";
import ModalBuscarProducto from "../../componente/ModalBuscarProducto.js";

const $ = (id) => document.getElementById(id);
const REPORTES_PRODUCTOS = {
    productos_listado: {
        titulo: "Listado de Productos",
        ayuda: "Elegí Resumido o Detallado y filtrá por descripción y estado.",
        empty: "Presiona Generar para visualizar el listado de productos.",
        endpoint: reporteProductoGeneralPdf,
        filename: "producto_listado.pdf",
        // El tipo (Resumido/Detallado) elige el endpoint al generar.
        listadoTipoEndpoints: {
            resumido: { endpoint: reporteProductoGeneralPdf, filename: "producto_listado_resumido.pdf" },
            detallado: { endpoint: reporteProductoDetallePdf, filename: "producto_listado_detallado.pdf" }
        },
        filtros: {
            descripcion: true,
            estado: true,
            deposito: false,
            soloConStock: false,
            listadoTipo: true
        }
    },
    stock_general: {
        titulo: "Stock General",
        ayuda: "Selecciona depósito y si deseas ver únicamente productos con stock disponible.",
        empty: "Presiona Generar para visualizar el reporte de stock seleccionado.",
        endpoint: reporteProductoStockPdf,
        filename: "producto_stock.pdf",
        filtros: {
            descripcion: true,
            estado: true,
            deposito: true,
            soloConStock: true
        }
    },
    lista_precios: {
        titulo: "Lista de Precios",
        ayuda: "Genera la vista de productos con sus precios activos cargados.",
        empty: "Presiona Generar para visualizar la lista de precios seleccionada.",
        endpoint: reporteProductoPreciosPdf,
        filename: "producto_precios.pdf",
        filtros: {
            descripcion: true,
            estado: true,
            deposito: false,
            soloConStock: false,
            corteProducto: true
        }
    },
    costos_general: {
        titulo: "Inventario Valorizado",
        ayuda: "Muestra el último costo, el costo promedio (CMP) y la valorización del stock.",
        empty: "Presiona Generar para visualizar el inventario valorizado.",
        endpoint: reporteProductoCostosPdf,
        filename: "inventario_valorizado.pdf",
        filtros: {
            descripcion: true,
            estado: true,
            deposito: false,
            soloConStock: true
        }
    },
    margenes_general: {
        titulo: "Márgenes de Ganancia",
        ayuda: "Compara el precio de venta (por tipo de precio y moneda) contra el costo (CMP).",
        empty: "Presiona Generar para visualizar el reporte de márgenes.",
        endpoint: reporteProductoMargenesPdf,
        filename: "producto_margenes.pdf",
        filtros: {
            descripcion: true,
            estado: true,
            deposito: false,
            soloConStock: false,
            tipoPrecio: true,
            moneda: true
        }
    },
    movimientos_stock: {
        titulo: "Movimientos de Stock",
        ayuda: "Filtra por producto, depósito, rango de fechas, tipo (entrada/salida) y origen.",
        empty: "Presiona Generar para visualizar el reporte de movimientos.",
        endpoint: reporteProductoMovimientosPdf,
        filename: "producto_movimientos.pdf",
        filtros: {
            descripcion: true,
            estado: false,
            deposito: true,
            soloConStock: false,
            fechas: true,
            tipoMov: true,
            origen: true
        }
    }
};

let reporteSeleccionadoActual = null;
let reporteProductosUrlActual = null;

cleanupLoader();

function limpiarUrlReporteProductos() {
    if (reporteProductosUrlActual) {
        URL.revokeObjectURL(reporteProductosUrlActual);
        reporteProductosUrlActual = null;
    }
}

function limpiarVistaPrevia() {
    $("visorReporteProductos").src = "";
    $("productoReporteEmpty").style.display = "";
    limpiarUrlReporteProductos();
}

function limpiarFiltrosReporte() {
    $("filtroDescripcionProducto").value = "";
    $("filtroEstadoProducto").value = "";
    $("filtroDepositoProducto").value = "";
    $("filtroSoloConStockProducto").checked = false;
    $("filtroTipoPrecioProducto").selectedIndex = 0;
    $("filtroMonedaProducto").selectedIndex = 0;
    $("filtroFechaDesdeProducto").value = "";
    $("filtroFechaHastaProducto").value = "";
    $("filtroTipoMovProducto").selectedIndex = 0;
    $("filtroOrigenProducto").selectedIndex = 0;
    $("filtroListadoTipoProducto").selectedIndex = 0;
    $("filtroCorteProductoProducto").checked = false;
    limpiarVistaPrevia();
}

function toggleFiltro(id, visible) {
    $(id).classList.toggle("d-none", !visible);
}

function aplicarConfiguracionFiltros(config) {
    toggleFiltro("filtroDescripcionWrap", config.descripcion);
    toggleFiltro("filtroEstadoWrap", config.estado);
    toggleFiltro("filtroDepositoWrap", config.deposito);
    toggleFiltro("filtroSoloConStockWrap", config.soloConStock);
    toggleFiltro("filtroTipoPrecioWrap", !!config.tipoPrecio);
    toggleFiltro("filtroMonedaWrap", !!config.moneda);
    toggleFiltro("filtroFechasWrap", !!config.fechas);
    toggleFiltro("filtroTipoOrigenWrap", !!(config.tipoMov || config.origen));
    toggleFiltro("filtroListadoTipoWrap", !!config.listadoTipo);
    toggleFiltro("filtroCorteProductoWrap", !!config.corteProducto);
}

function setParametrosOcultos(ocultar) {
    const layout = document.querySelector(".reportes-layout");
    const boton = $("btnToggleParametros");
    if (!layout || !boton) return;
    layout.classList.toggle("reportes-params-ocultos", ocultar);
    const icono = boton.querySelector("i");
    if (icono) icono.className = ocultar ? "fa-solid fa-compress" : "fa-solid fa-expand";
    boton.title = ocultar ? "Mostrar parámetros" : "Ocultar parámetros";
}

function mostrarCatalogoReportes() {
    $("reportesCatalogoProducto").classList.remove("d-none");
    $("reportesDetalleProducto").classList.add("d-none");
    reporteSeleccionadoActual = null;
    limpiarFiltrosReporte();
}

function mostrarDetalleReporte(reporteId) {
    const reporte = REPORTES_PRODUCTOS[reporteId];
    if (!reporte) {
        return;
    }

    reporteSeleccionadoActual = reporteId;
    setParametrosOcultos(false);   // al abrir un reporte, los parámetros arrancan visibles
    $("reportesDetalleProductoTitulo").textContent = reporte.titulo;
    $("reportesProductoEmptyTexto").textContent = reporte.empty;
    aplicarConfiguracionFiltros(reporte.filtros);
    $("reportesCatalogoProducto").classList.add("d-none");
    $("reportesDetalleProducto").classList.remove("d-none");
    limpiarFiltrosReporte();
}

async function cargarDepositosReporte() {
    try {
        const response = await postData(listDeposito, {
            texto: "",
            limit: 0,
            offset: 0
        }, "Depósito");

        const options = response.success ? (response.objectsList || []) : [];
        $("filtroDepositoProducto").innerHTML = '<option value="">Todos los depósitos</option>' + options
            .map((item) => `<option value="${item.depid}">${item.depnom}</option>`)
            .join("");
    } catch (error) {
        console.error("Error cargando depósitos para reportes de productos:", error);
        $("filtroDepositoProducto").innerHTML = '<option value="">Todos los depósitos</option>';
    }
}

function obtenerPayloadReporte() {
    return {
        texto: $("filtroDescripcionProducto").value.trim() || null,
        activo: $("filtroEstadoProducto").value === "" ? null : $("filtroEstadoProducto").value === "true",
        idDeposito: $("filtroDepositoProducto").value ? Number($("filtroDepositoProducto").value) : null,
        soloConStock: $("filtroSoloConStockProducto").checked ? true : null,
        tipoPrecio: $("filtroTipoPrecioProducto").value ? Number($("filtroTipoPrecioProducto").value) : null,
        moneda: $("filtroMonedaProducto").value || null,
        fechaDesde: $("filtroFechaDesdeProducto").value || null,
        fechaHasta: $("filtroFechaHastaProducto").value || null,
        tipoMovimiento: $("filtroTipoMovProducto").value || null,
        origen: $("filtroOrigenProducto").value || null,
        corteProducto: $("filtroCorteProductoProducto").checked ? true : null
    };
}

async function cargarOpcionesMargenes() {
    try {
        const [tipos, monedas] = await Promise.all([
            getData(getUrlAllTiposPrecios, "Tipo de precio"),
            getData(getUrlAllMonedas, "Moneda")
        ]);
        const tiposList = tipos.success ? (tipos.objectsList || []) : [];
        const monedasList = monedas.success ? (monedas.objectsList || []) : [];
        $("filtroTipoPrecioProducto").innerHTML = tiposList
            .map((item) => `<option value="${item.value}">${item.optionText}</option>`)
            .join("");
        $("filtroMonedaProducto").innerHTML = monedasList
            .map((item) => `<option value="${item.value}">${item.value} - ${item.optionText}</option>`)
            .join("");
    } catch (error) {
        console.error("Error cargando tipos de precio / monedas para márgenes:", error);
    }
}

async function generarReporteProductos() {
    if (!reporteSeleccionadoActual) {
        showWarningToast("Selecciona un reporte", "Primero debes elegir el reporte de productos que deseas visualizar.", 2500);
        return;
    }

    const configuracion = REPORTES_PRODUCTOS[reporteSeleccionadoActual];
    if (!configuracion?.endpoint) {
        showWarningToast("Reporte pendiente", "Ese reporte todavía no tiene endpoint configurado.", 2500);
        return;
    }

    // Si el reporte tiene tipos (Resumido/Detallado), el select elige endpoint y nombre de archivo.
    let endpoint = configuracion.endpoint;
    let filename = configuracion.filename;
    if (configuracion.listadoTipoEndpoints) {
        const tipo = $("filtroListadoTipoProducto").value || "resumido";
        const elegido = configuracion.listadoTipoEndpoints[tipo] || configuracion.listadoTipoEndpoints.resumido;
        endpoint = elegido.endpoint;
        filename = elegido.filename;
    }

    try {
        showLoader();
        const { blob } = await postBinaryData(
            endpoint,
            obtenerPayloadReporte(),
            filename,
            "Reporte de productos"
        );

        limpiarUrlReporteProductos();
        reporteProductosUrlActual = URL.createObjectURL(blob);
        $("visorReporteProductos").src = reporteProductosUrlActual;
        $("productoReporteEmpty").style.display = "none";
    } catch (error) {
        console.error(error);
    } finally {
        hideLoader();
    }
}

function descargarExcelProductos() {
    if (!reporteSeleccionadoActual) {
        showWarningToast("Selecciona un reporte", "Primero debes elegir el reporte que deseas exportar.", 2500);
        return;
    }

    showWarningToast(
        "Excel pendiente",
        "El PDF ya está conectado. El botón de Excel queda preparado hasta que exista su endpoint en el backend.",
        3200
    );
}

// Buscador de productos (sin depósito): al seleccionar, su descripción va al filtro.
const modalProductoReporte = new ModalBuscarProducto({
    onSelect: (producto) => {
        $("filtroDescripcionProducto").value = producto.descripcion || "";
    }
});

function abrirModalProductoReporte() {
    modalProductoReporte.abrir({ query: $("filtroDescripcionProducto").value.trim() });
}

async function init() {
    await cargarDepositosReporte();
    await cargarOpcionesMargenes();

    document.querySelectorAll("[data-reporte-producto]").forEach((button) => {
        button.addEventListener("click", () => {
            mostrarDetalleReporte(button.dataset.reporteProducto);
        });
    });

    $("btnVolverReportesProductos").addEventListener("click", mostrarCatalogoReportes);
    $("btnDescargarExcelProductos").addEventListener("click", descargarExcelProductos);
    $("btnBuscarProductoReporte").addEventListener("click", abrirModalProductoReporte);
    $("btnToggleParametros").addEventListener("click", () => {
        const oculto = document.querySelector(".reportes-layout").classList.contains("reportes-params-ocultos");
        setParametrosOcultos(!oculto);
    });
    $("btnGenerarReporteProductos").addEventListener("click", () => {
        void generarReporteProductos();
    });

    window.addEventListener("beforeunload", limpiarUrlReporteProductos);
    mostrarCatalogoReportes();
}

void init();
