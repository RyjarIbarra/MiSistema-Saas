package com.MiSistemaReport.ModelsDto.Report;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Fila del reporte de Estado de Cuenta (cuota de una factura a crédito). Valores ya formateados. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class EstadoCuentaFilaDto {
    private String clienteRuc;     // para el corte por cliente
    private String clienteNombre;  // para el corte por cliente
    private String tipodoc;        // tipo de documento (Factura, Nota de Crédito, ...)
    private String factura;        // docnrocompleto (001-001-0001258)
    private String fechaEmision;   // dd/MM/yyyy
    private String cuota;          // "nro/total" (ej. 1/1); la entrega es 0/N
    private String vencimiento;    // dd/MM/yyyy
    private String monto;          // formateado por moneda
    private String saldo;          // formateado por moneda
    private String estado;         // PENDIENTE / PAGADA / ANULADA

    // Subtotal del cliente (mismo valor en todas sus filas; se muestra en el pie del corte).
    private String clienteTotalMonto;
    private String clienteTotalSaldo;
}
