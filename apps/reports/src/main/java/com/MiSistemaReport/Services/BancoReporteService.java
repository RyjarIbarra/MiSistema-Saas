package com.MiSistemaReport.Services;

import com.MiSistemaReport.ModelsDto.Report.Banco.LibroMovimientoRequest;
import org.springframework.http.ResponseEntity;

public interface BancoReporteService {
    ResponseEntity<byte[]> generarLibroMovimientoPdf(LibroMovimientoRequest request);
}
