package com.MiSistemaReport.ModelsDto.Report.Producto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@AllArgsConstructor
@NoArgsConstructor
@Data
public class ProductoReporteRequest {
    private String texto;
    private Boolean activo;
    private Long idDeposito;
    private Boolean soloConStock;
    private Integer tipoPrecio;   // reporte de márgenes: contra qué tipo de precio comparar
    private String moneda;        // reporte de márgenes: moneda del precio (default PYG)
    private String fechaDesde;    // reporte de movimientos: 'yyyy-MM-dd' (inclusive)
    private String fechaHasta;    // reporte de movimientos: 'yyyy-MM-dd' (inclusive)
    private String tipoMovimiento; // reporte de movimientos: 'ENTRADA' | 'SALIDA' (null = todos)
    private String origen;        // reporte de movimientos: 'FC' | 'FV' | 'AJS' (null = todos)
    private Boolean corteProducto; // lista de precios: true = agrupa por producto
}
