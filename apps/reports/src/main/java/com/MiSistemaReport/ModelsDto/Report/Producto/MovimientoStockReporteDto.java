package com.MiSistemaReport.ModelsDto.Report.Producto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@AllArgsConstructor
@NoArgsConstructor
@Data
public class MovimientoStockReporteDto {
    private String fecha;         // dd/MM/yyyy
    private String producto;
    private String deposito;
    private String origen;        // etiqueta (Compra / Venta / Ajuste de Stock)
    private String tipo;          // Entrada / Salida
    private String cantidad;      // formateado
    private String costoUnitario; // formateado por moneda (PYG sin decimales)
    private String costoTotal;
    private String documento;     // documento_referencia
}
