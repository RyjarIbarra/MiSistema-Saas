package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * Cuota de una compra a crédito (espejo de {@link Documento}→documento_cuota para ventas).
 * La entrega inicial se guarda como cuota 0. {@code ccusaldo} arranca = {@code ccumonto} y baja al pagar.
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class CompraCuota {
    private long ccuid;
    private long ccucompraid;
    private int ccunumero;
    private int ccucantcuotas;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate ccufecvto;

    private double ccumonto;
    private double ccusaldo;
    private String ccuestado;      // PENDIENTE / PAGADA / ANULADA
    private String ccunrocomp;     // nº del comprobante del proveedor
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate ccufeccompra;
    private String ccumoneda;
    private String ccuestab;
    private Long ccuprvid;
    private String ccuprvrazon;
    private String ccutipdoc;
}
