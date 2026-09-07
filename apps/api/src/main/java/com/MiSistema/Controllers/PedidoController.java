package com.MiSistema.Controllers;

import com.MiSistema.Modelos.Pedido;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.Services.PedidoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@CrossOrigin
@RestController
@RequiredArgsConstructor
@RequestMapping("/pedido")
public class PedidoController {

    private final PedidoService pedidoService;

    @PostMapping("/list")
    public ResponseEntity<DefaultResponse<Pedido>> lista(@RequestBody ChequeFiltro filtro) {
        return pedidoService.list(filtro);
    }

    @GetMapping("/getById")
    public ResponseEntity<DefaultResponse<Pedido>> getById(@RequestParam(name = "id", defaultValue = "0") long id) {
        return pedidoService.getById(id);
    }

    @PostMapping("/crear")
    public ResponseEntity<DefaultResponse<Pedido>> crear(@RequestBody Pedido pedido) {
        return pedidoService.crear(pedido);
    }

    @PutMapping("/actualizar")
    public ResponseEntity<DefaultResponse<Pedido>> actualizar(@RequestBody Pedido pedido) {
        return pedidoService.actualizar(pedido);
    }

    @PutMapping("/anular")
    public ResponseEntity<DefaultResponse<String>> anular(@RequestParam("id") long id,
                                                          @RequestParam("motivo") String motivo,
                                                          @RequestParam(name = "usu", required = false) Integer usu) {
        return pedidoService.anular(id, motivo, usu);
    }

    @DeleteMapping("/eliminar")
    public ResponseEntity<DefaultResponse<String>> eliminar(@RequestParam(name = "id", defaultValue = "0") long id) {
        return pedidoService.eliminar(id);
    }
}
