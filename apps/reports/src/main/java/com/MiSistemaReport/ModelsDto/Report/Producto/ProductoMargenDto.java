package com.MiSistemaReport.ModelsDto.Report.Producto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@AllArgsConstructor
@NoArgsConstructor
@Data
public class ProductoMargenDto {
    private long proid;
    private String gtin;
    private String prodesc;
    private String precioVenta;   // importes ya formateados por moneda (PYG sin decimales)
    private String costo;         // costo promedio (CMP)
    private String margen;        // precioVenta - costo
    private String margenPct;     // margen / precioVenta * 100 (ej. "35,0%")
}
