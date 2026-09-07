package com.MiSistema.ModelsDto.Compra;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Cuota pendiente de pago de un proveedor (para el módulo de Pagos). Espejo de CuotaPendienteDto. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class CuotaCompraPendienteDto {
    private long ccuid;
    private long ccucompraid;
    private String ccuestab;        // establecimiento del comprobante
    private String tipodoc;         // tipo de comprobante (FAC, ...)
    private String nrocomp;         // nº del comprobante del proveedor
    private int ccunumero;
    private int ccucantcuotas;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate ccufecvto;

    private double ccumonto;
    private double ccusaldo;
    private String ccumoneda;
}
