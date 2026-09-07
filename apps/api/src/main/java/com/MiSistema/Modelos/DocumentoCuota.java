package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * Cuota de una factura a crédito (plan de pagos). Se genera al emitir cuando la condición de
 * venta es crédito: el saldo financiado (total - entrega) se reparte en N cuotas mensuales.
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class DocumentoCuota {
    private long dcuid;
    private long dcudocid;
    private int dcunumero;
    private int dcucantcuotas;   // total de cuotas financiadas (para mostrar "1/1")

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dcufecvto;

    private double dcumonto;
    private double dcusaldo;     // pendiente por cobrar (arranca = monto)
    private String dcuestado;    // PENDIENTE / PAGADA / ANULADA

    // Datos de la factura de origen (denormalizados para recibos/reportes)
    private String dcunrofactura;   // nº completo: 001-001-0001258

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dcufecfactura;

    private String dcumoneda;
    private String dcuestab;        // establecimiento (sucursal) de la factura
    private Long dcucliid;          // cliente de la factura
    private String dcutipdoc;       // código del tipo de documento (FAC, NCR, ...)
    private String dcutipdesc;      // descripción del tipo de documento
}
