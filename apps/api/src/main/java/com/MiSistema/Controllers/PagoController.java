package com.MiSistema.Controllers;

import com.MiSistema.Modelos.Pago;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.Services.PagoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@CrossOrigin
@RestController
@RequiredArgsConstructor
@RequestMapping("/pago")
public class PagoController {

    private final PagoService pagoService;

    @PostMapping("/list")
    public ResponseEntity<DefaultResponse<Pago>> lista(@RequestBody ChequeFiltro filtro) {
        return pagoService.list(filtro);
    }

    @GetMapping("/getById")
    public ResponseEntity<DefaultResponse<Pago>> getById(@RequestParam(name = "id", defaultValue = "0") long id) {
        return pagoService.getById(id);
    }

    @GetMapping("/siguienteNumero")
    public ResponseEntity<DefaultResponse<String>> siguienteNumero() {
        return pagoService.siguienteNumero();
    }

    @PostMapping("/crear")
    public ResponseEntity<DefaultResponse<Pago>> crear(@RequestBody Pago pago) {
        return pagoService.crear(pago);
    }

    @PutMapping("/actualizar")
    public ResponseEntity<DefaultResponse<Pago>> actualizar(@RequestBody Pago pago) {
        return pagoService.actualizar(pago);
    }

    @DeleteMapping("/eliminar")
    public ResponseEntity<DefaultResponse<String>> eliminar(@RequestParam(name = "id", defaultValue = "0") long id) {
        return pagoService.eliminar(id);
    }

    @PutMapping("/anular")
    public ResponseEntity<DefaultResponse<String>> anular(@RequestParam("id") long id,
                                                          @RequestParam("motivo") String motivo,
                                                          @RequestParam(name = "usu", required = false) Integer usu) {
        return pagoService.anular(id, motivo, usu);
    }
}
