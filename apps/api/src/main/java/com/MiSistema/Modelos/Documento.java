package com.MiSistema.Modelos;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@AllArgsConstructor
@NoArgsConstructor
@Data
public class Documento {
    private long docid;

    // Identificación fiscal
    private String doctipdoc;          // FK tipo_documento.tdocodigo
    private long doctimbrado;          // FK timbrado.timid
    private String docestab;           // snapshot del timbrado
    private String docpunexp;          // snapshot del timbrado
    private int docnumero;             // asignado por fn_timbrado_siguiente_numero
    private String docnrocompleto;     // GENERATED: 001-001-0000123 (solo lectura)
    private String docmodalid;         // snapshot: P/A/E
    private boolean doccontingen;

    // Fechas
    private LocalDateTime docfecemi;
    private LocalDate docfecvto;

    // Relaciones internas
    private long doccliid;
    private Long doccajaap;            // nullable

    // Snapshot fiscal de la contraparte
    private String doclirazon;
    private String docliruc;
    private String doclidirec;

    // Condición comercial
    private String doccondvta;         // C contado, R crédito
    private int doccuotas;
    private double docentrega;         // entrega inicial en crédito (transient: para generar cuotas, no se persiste)

    // Moneda
    private String docmoneda;
    private double doctipcambio;       // default 1

    // Totales
    private double docexentas;
    private double docexoneradas;
    private double docgravada5;
    private double docgravada10;
    private double dociva5;
    private double dociva10;
    private double doctotiva;
    private double doctotdesc;
    private double doctotal;

    // Estado
    private String docestado;          // EMITIDO / ANULADO
    private String docmotanul;
    private LocalDateTime docfecanul;
    private Integer docusuanul;

    // Depósito elegido en pantalla para el movimiento de stock (no se persiste en documento;
    // solo se usa al emitir cuando la empresa no fuerza un depósito por defecto en venta).
    private Long docdepid;

    // Pedido de origen cuando la factura se emite desde un pedido (no se persiste en documento;
    // al emitir se marca ese pedido como FACTURADO dentro de la misma transacción).
    private Long docpedid;

    // Varios y auditoría
    private String docobserva;
    private LocalDateTime doccreated;  // solo lectura
    private LocalDateTime docupdated;  // solo lectura
    private Integer docusucrea;

    // Detalle
    private List<DocumentoDetalle> detalle;

    // Cuotas (crédito): se generan al emitir y se leen al consultar el documento.
    private List<DocumentoCuota> cuotas;

    // Medios de cobro de una venta a CONTADO (transient: se crean los instrumentos al emitir, no se listan acá).
    private List<DocumentoMedio> medios;
}
