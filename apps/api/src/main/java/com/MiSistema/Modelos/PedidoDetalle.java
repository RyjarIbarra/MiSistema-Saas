package com.MiSistema.Modelos;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Línea de un pedido de venta. Mismos campos fiscales que documento_detalle (precio con IVA
 * incluido) para que el pase a factura sea directo.
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class PedidoDetalle {
    private long pdid;
    private long pdpedid;
    private int pdorden;
    private Long pdproid;             // nullable — concepto libre
    private String pdcodigo;          // snapshot código/gtin
    private String pddescri;          // snapshot descripción
    private double pdcantidad;
    private double pdprecio;          // precio unitario con IVA incluido
    private int pdafectiva;           // 1 grav, 2 exon, 3 exen, 4 parcial
    private int pdtasaiva;            // 0, 5 o 10
    private double pdpropiva;         // proporción gravada 0-100
    private double pdbaseimp;         // base imponible
    private double pdmontoiva;        // IVA de la línea
    private double pdsubtotal;        // total con IVA
}
