package com.MiSistemaReport.Controllers;

import com.MiSistemaReport.ModelsDto.Report.Banco.LibroMovimientoRequest;
import com.MiSistemaReport.Services.BancoReporteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@CrossOrigin
@RestController
@RequestMapping("/banco/report")
@RequiredArgsConstructor
public class BancoReporteController {

    private final BancoReporteService bancoReporteService;

    @PostMapping(value = "/libro-movimiento/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> libroMovimientoPdf(@RequestBody(required = false) LibroMovimientoRequest request) {
        return bancoReporteService.generarLibroMovimientoPdf(request);
    }
}
