package com.MiSistema.Controllers;

import com.MiSistema.Modelos.Compra;
import com.MiSistema.Modelos.CompraMedio;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.Compra.CuotaCompraPendienteDto;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.Services.CompraService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@CrossOrigin
@RestController
@RequestMapping("/compra")
@RequiredArgsConstructor
public class CompraController {

    private final CompraService compraService;

    @PostMapping("/list")
    public ResponseEntity<DefaultResponse<Compra>> lista(@RequestBody ChequeFiltro filtro) {
        return compraService.list(filtro);
    }

    @GetMapping("/getById")
    public ResponseEntity<DefaultResponse<Compra>> getById(@RequestParam(name = "id", defaultValue = "0") long id) {
        return compraService.getById(id);
    }

    @PostMapping("/crear")
    public ResponseEntity<DefaultResponse<Compra>> crear(@RequestBody Compra compra) {
        return compraService.crear(compra);
    }

    @PutMapping("/actualizar")
    public ResponseEntity<DefaultResponse<Compra>> actualizar(@RequestBody Compra compra) {
        return compraService.actualizar(compra);
    }

    @PutMapping("/confirmar")
    public ResponseEntity<DefaultResponse<String>> confirmar(@RequestParam("id") long id,
                                                             @RequestParam(name = "usu", required = false) Integer usu,
                                                             @RequestBody(required = false) List<CompraMedio> medios) {
        return compraService.confirmar(id, usu, medios);
    }

    @PutMapping("/anular")
    public ResponseEntity<DefaultResponse<String>> anular(@RequestParam("id") long id,
                                                          @RequestParam("motivo") String motivo,
                                                          @RequestParam(name = "usu", required = false) Integer usu) {
        return compraService.anular(id, motivo, usu);
    }

    @DeleteMapping("/eliminar")
    public ResponseEntity<DefaultResponse<String>> eliminar(@RequestParam(name = "id", defaultValue = "0") long id) {
        return compraService.eliminar(id);
    }

    @GetMapping("/cuotasPendientes")
    public ResponseEntity<DefaultResponse<CuotaCompraPendienteDto>> cuotasPendientes(
            @RequestParam(name = "prvid", defaultValue = "0") long prvid) {
        return compraService.cuotasPendientes(prvid);
    }
}
