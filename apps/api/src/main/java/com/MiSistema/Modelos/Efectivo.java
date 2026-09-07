package com.MiSistema.Modelos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Asiento de efectivo (caja/tesorería) genérico y multi-uso. Cada asiento conoce su origen
 * ({@code eforigen} + {@code efidref}) para reutilizarlo en todo el sistema.
 */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class Efectivo {
    private long efid;
    private String eforigen;     // módulo de origen (COBRO, VENTA, GASTO, ...)
    private Long efidref;        // id del registro de origen
    private String eftipo;       // INGRESO / EGRESO

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate effecha;

    private double efmonto;
    private String efmoneda;
    private String efconcepto;
    private String efestado;     // VIGENTE / ANULADO
    private LocalDateTime efcreated;
    private Integer efusucrea;
}
