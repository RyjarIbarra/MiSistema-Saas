package com.MiSistema.Modelos;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/** Línea de una compra: un producto a un depósito, con su IVA. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class CompraDetalle {
    private long cdid;
    private long cdcompraid;
    private int cdorden;
    private long cdproid;
    private String cddescri;
    private long cddepid;            // depósito de la línea
    private BigDecimal cdcantidad;
    private BigDecimal cdcosto;      // costo unitario (IVA incluido)
    private int cdafectiva;          // 1 grav / 2 exon / 3 exento / 4 grav parcial
    private int cdtasaiva;           // 0 / 5 / 10
    private BigDecimal cdpropiva;
    private BigDecimal cdbaseimp;    // base imponible (calculada)
    private BigDecimal cdmontoiva;   // IVA del ítem (calculado)
    private BigDecimal cdsubtotal;   // cantidad * costo

    // Solo lectura
    private String depnombre;
}
