package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Compra a un proveedor: registra el comprobante, mueve stock por depósito e integra con órdenes de pago. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class Compra {
    private long compraid;
    private int compnumero;
    private int compejercicio;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate compfecha;
    private long compprvid;
    private String compprvrazon;
    private String compprvruc;
    private String comptipdoc;
    private String comptimbrado;
    private String compestab;
    private String comppunexp;
    private Integer compnrocomp;
    private boolean compelectronica;
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate compfecvto;     // fecha de vencimiento del comprobante
    private String compcondicion;    // CONTADO / CREDITO
    private int compcuotas;          // nº de cuotas financiadas (crédito)
    private double compentrega;      // entrega inicial (crédito); no se financia
    private String compmoneda;
    private BigDecimal comptipcambio;
    private long compdepid;          // depósito por defecto
    private BigDecimal compgrav10;
    private BigDecimal compiva10;
    private BigDecimal compgrav5;
    private BigDecimal compiva5;
    private BigDecimal compexenta;
    private BigDecimal comptotal;
    private String compestado;       // BORRADOR, CONFIRMADA, ANULADA
    private String compobserva;
    private String compmotanul;
    private LocalDateTime compfecanul;
    private Integer compusuanul;
    private LocalDateTime compcreated;
    private Integer compusucrea;

    // Detalle (transient)
    private List<CompraDetalle> detalles;

    // Cuotas de crédito (transient, solo lectura en getById)
    private List<CompraCuota> cuotas;

    // Solo lectura
    private String depnombre;
}
