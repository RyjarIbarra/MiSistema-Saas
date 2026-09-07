package com.MiSistemaReport.ModelsDto.Report.Banco;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/** Filtros del reporte Libro de Movimientos Bancarios: cuenta (obligatoria) y rango de fechas. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class LibroMovimientoRequest {
    private Long cbaid;             // cuenta bancaria (obligatoria)

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate fechaDesde;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate fechaHasta;
}
