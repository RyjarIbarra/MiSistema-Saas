package com.MiSistema.Controllers;

import com.MiSistema.Modelos.Recibo;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.Services.ReciboService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@CrossOrigin
@RestController
@RequiredArgsConstructor
@RequestMapping("/recibo")
public class ReciboController {

    private final ReciboService reciboService;

    @PostMapping("/list")
    public ResponseEntity<DefaultResponse<Recibo>> lista(@RequestBody ChequeFiltro filtro) {
        return reciboService.list(filtro);
    }

    @GetMapping("/getById")
    public ResponseEntity<DefaultResponse<Recibo>> getById(@RequestParam(name = "id", defaultValue = "0") long id) {
        return reciboService.getById(id);
    }

    @GetMapping("/siguienteNumero")
    public ResponseEntity<DefaultResponse<String>> siguienteNumero() {
        return reciboService.siguienteNumero();
    }

    @PostMapping("/crear")
    public ResponseEntity<DefaultResponse<Recibo>> crear(@RequestBody Recibo recibo) {
        return reciboService.crear(recibo);
    }

    @PutMapping("/actualizar")
    public ResponseEntity<DefaultResponse<Recibo>> actualizar(@RequestBody Recibo recibo) {
        return reciboService.actualizar(recibo);
    }

    @DeleteMapping("/eliminar")
    public ResponseEntity<DefaultResponse<String>> eliminar(@RequestParam(name = "id", defaultValue = "0") long id) {
        return reciboService.eliminar(id);
    }

    @PutMapping("/anular")
    public ResponseEntity<DefaultResponse<String>> anular(@RequestParam("id") long id,
                                                          @RequestParam("motivo") String motivo,
                                                          @RequestParam(name = "usu", required = false) Integer usu) {
        return reciboService.anular(id, motivo, usu);
    }
}
