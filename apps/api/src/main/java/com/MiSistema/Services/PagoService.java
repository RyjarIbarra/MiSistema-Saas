package com.MiSistema.Services;

import com.MiSistema.Modelos.Pago;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import org.springframework.http.ResponseEntity;

/** Pagos a proveedores de cuotas de compras a crédito (espejo de ReciboService para cobros). */
public interface PagoService {
    ResponseEntity<DefaultResponse<Pago>> list(ChequeFiltro filtro);
    ResponseEntity<DefaultResponse<Pago>> getById(long id);
    ResponseEntity<DefaultResponse<Pago>> crear(Pago pago);          // emite el pago y paga las cuotas
    ResponseEntity<DefaultResponse<Pago>> actualizar(Pago pago);     // revierte los pagos previos y reaplica
    ResponseEntity<DefaultResponse<String>> anular(long id, String motivo, Integer usu); // revierte los pagos
    ResponseEntity<DefaultResponse<String>> eliminar(long id);       // revierte (si estaba emitido) y borra
    ResponseEntity<DefaultResponse<String>> siguienteNumero();       // sugiere el próximo nº de pago
}
