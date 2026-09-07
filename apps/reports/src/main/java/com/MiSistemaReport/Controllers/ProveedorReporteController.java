package com.MiSistemaReport.Controllers;

import com.MiSistemaReport.ModelsDto.Report.EstadoCuentaProveedorRequest;
import com.MiSistemaReport.Services.ProveedorReporteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@CrossOrigin
@RestController
@RequestMapping("/proveedor/report")
@RequiredArgsConstructor
public class ProveedorReporteController {

    private final ProveedorReporteService proveedorReporteService;

    @PostMapping(value = "/estado-cuenta/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> estadoCuentaPdf(@RequestBody(required = false) EstadoCuentaProveedorRequest request) {
        return proveedorReporteService.generarEstadoCuentaPdf(request);
    }
}
