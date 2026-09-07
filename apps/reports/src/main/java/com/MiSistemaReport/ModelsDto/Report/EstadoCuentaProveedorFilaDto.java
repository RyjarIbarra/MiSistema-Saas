package com.MiSistemaReport.ModelsDto.Report;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Fila del Estado de Cuenta de Proveedores (cuota de una compra a crédito). Valores ya formateados. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class EstadoCuentaProveedorFilaDto {
    private String proveedorRuc;     // para el corte por proveedor
    private String proveedorNombre;  // para el corte por proveedor
    private String tipodoc;          // tipo de comprobante (Factura, ...)
    private String comprobante;      // nº del comprobante del proveedor
    private String fechaCompra;      // dd/MM/yyyy
    private String cuota;            // "nro/total" (ej. 1/3); la entrega es 0/N
    private String vencimiento;      // dd/MM/yyyy
    private String monto;            // formateado por moneda
    private String saldo;            // formateado por moneda
    private String estado;           // PENDIENTE / PAGADA / ANULADA

    // Subtotal del proveedor (mismo valor en todas sus filas; se muestra en el pie del corte).
    private String proveedorTotalMonto;
    private String proveedorTotalSaldo;
}
