package com.MiSistemaReport.ModelsDto.Report.Producto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@AllArgsConstructor
@NoArgsConstructor
@Data
public class ProductoCostoDto {
    private long proid;
    private String gtin;
    private String prodesc;
    private String unidad;
    private String cantidad;        // stock total (todos los depósitos), ya formateado
    private String costoUltimo;     // importes ya formateados por moneda (PYG sin decimales)
    private String costoPromedio;
    private String valorizado;      // cantidad * costoPromedio
}
