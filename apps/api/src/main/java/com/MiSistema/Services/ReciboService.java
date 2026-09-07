package com.MiSistema.Services;

import com.MiSistema.Modelos.Recibo;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import org.springframework.http.ResponseEntity;

import java.sql.Connection;
import java.sql.SQLException;

public interface ReciboService {
    ResponseEntity<DefaultResponse<Recibo>> list(ChequeFiltro filtro);
    ResponseEntity<DefaultResponse<Recibo>> getById(long id);
    ResponseEntity<DefaultResponse<Recibo>> crear(Recibo recibo);          // emite el recibo y cobra las cuotas
    ResponseEntity<DefaultResponse<Recibo>> actualizar(Recibo recibo);     // revierte los cobros previos y reaplica
    ResponseEntity<DefaultResponse<String>> anular(long id, String motivo, Integer usu); // revierte los cobros
    ResponseEntity<DefaultResponse<String>> eliminar(long id);             // revierte (si estaba emitido) y borra
    ResponseEntity<DefaultResponse<String>> siguienteNumero();             // sugiere el próximo nº de cobro

    /**
     * Si un cheque de tercero proviene de un cobro, revierte ese cobro al devolverse el cheque:
     * devuelve el saldo a las cuotas y anula los demás instrumentos del recibo (movimiento
     * bancario / efectivo), dejando el recibo ANULADO. El cheque que dispara la devolución NO se
     * toca acá (queda DEVUELTO). Se ejecuta dentro de la transacción de la devolución (misma Connection).
     * Si el cheque no está ligado a ningún recibo (o el recibo ya está anulado), no hace nada.
     */
    void revertirPorChequeDevuelto(Connection conn, long chtid) throws SQLException;
}
