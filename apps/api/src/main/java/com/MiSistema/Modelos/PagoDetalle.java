package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Cuota de compra pagada por un pago (espejo de {@link ReciboDetalle}). */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class PagoDetalle {
    private long pdid;
    private long pdpagid;
    private long pdcuoid;          // compra_cuota.ccuid pagada
    private Long pdcompraid;       // compra.compraid (referencia)
    private String pdnrocomp;
    private Integer pdnrocuota;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate pdvencimiento;

    private double pdimporte;
}
