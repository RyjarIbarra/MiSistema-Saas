package com.MiSistema.Controllers;

import com.MiSistema.Modelos.Efectivo;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Filter.DefaultFilter;
import com.MiSistema.Services.EfectivoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@CrossOrigin
@RestController
@RequiredArgsConstructor
@RequestMapping("/efectivo")
public class EfectivoController {

    private final EfectivoService efectivoService;

    @PostMapping("/list")
    public ResponseEntity<DefaultResponse<Efectivo>> lista(@RequestBody DefaultFilter filtro) {
        return efectivoService.list(filtro);
    }
}
