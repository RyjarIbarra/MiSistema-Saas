package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Pedido de venta: comprobante interno (sin timbrado) que luego se factura desde
 * Facturación Venta. No mueve stock; el stock se descuenta recién al emitir la factura.
 * Numeración correlativa propia por ejercicio (fn_pedido_siguiente_numero).
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class Pedido {
    private long pedid;

    // Numeración interna
    private int pednumero;
    private int pedejercicio;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate pedfecha;

    // Cliente (id + snapshot fiscal de la contraparte)
    private long pedcliid;
    private String pedlirazon;
    private String pedliruc;
    private String pedlidirec;

    // Condición comercial y moneda
    private String pedcondvta;         // C contado, R crédito
    private String pedmoneda;
    private double pedtipcambio;       // default 1
    private Long peddepid;             // depósito elegido (para cuando se facture)

    // Totales
    private double pedexentas;
    private double pedexoneradas;
    private double pedgravada5;
    private double pedgravada10;
    private double pediva5;
    private double pediva10;
    private double pedtotiva;
    private double pedtotdesc;
    private double pedtotal;

    // Estado y vínculo con la factura generada
    private String pedestado;          // PENDIENTE / FACTURADO / ANULADO
    private Long peddocid;             // documento generado al facturar (nullable)

    // Varios y anulación
    private String pedobserva;
    private String pedmotanul;
    private LocalDateTime pedfecanul;
    private Integer pedusuanul;

    // Auditoría
    private LocalDateTime pedcreated;  // solo lectura
    private Integer pedusucrea;

    // Detalle
    private List<PedidoDetalle> detalle;

    // Solo lectura (JOIN): número del documento cuando el pedido ya fue facturado
    private String docnrocompleto;
}
