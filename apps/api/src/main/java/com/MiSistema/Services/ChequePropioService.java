package com.MiSistema.Services;

import com.MiSistema.Modelos.ChequePropio;
import com.MiSistema.ModelsDto.Banco.ChequeAccion;
import com.MiSistema.ModelsDto.Banco.ChequeFiltro;
import com.MiSistema.ModelsDto.DefaultResponse;
import org.springframework.http.ResponseEntity;

import java.sql.Connection;
import java.sql.SQLException;

public interface ChequePropioService {
    ResponseEntity<DefaultResponse<ChequePropio>> list(ChequeFiltro filtro);
    ResponseEntity<DefaultResponse<ChequePropio>> getById(long id);

    /** Emite un cheque: reserva el número del talonario y genera el movimiento de libro (tipo CHE) a la fecha de pago. */
    ResponseEntity<DefaultResponse<ChequePropio>> emitir(ChequePropio ch);

    /** EMITIDO → ENTREGADO. */
    ResponseEntity<DefaultResponse<String>> entregar(ChequeAccion a);

    /** EMITIDO/ENTREGADO → COBRADO (confirmación de débito; el saldo ya bajó al emitir). */
    ResponseEntity<DefaultResponse<String>> cobrar(ChequeAccion a);

    /** EMITIDO/ENTREGADO → RECHAZADO: genera el movimiento de reversión (tipo CHR) que devuelve el importe. */
    ResponseEntity<DefaultResponse<String>> rechazar(ChequeAccion a);

    /** EMITIDO → ANULADO (antes de entregarse): anula el movimiento de la emisión. */
    ResponseEntity<DefaultResponse<String>> anular(ChequeAccion a);

    /**
     * Emite un cheque propio dentro de la transacción del llamador (p. ej. al pagar una compra): reserva
     * el número del talonario, genera el movimiento de libro (tipo CHE) y devuelve el chpid. No abre conexión.
     */
    long emitirInterno(Connection conn, ChequePropio ch) throws SQLException;

    /** Anula un cheque propio EMITIDO dentro de la transacción del llamador (anula su movimiento). */
    void anularInterno(Connection conn, long chpid) throws SQLException;

    /** Borra físicamente un cheque propio EMITIDO y su movimiento (al eliminar su origen). */
    void eliminarInterno(Connection conn, long chpid) throws SQLException;

    /**
     * Revierte el cheque al anular/eliminar el pago que lo generó, según su estado:
     *  - EMITIDO → si {@code eliminando} se borra el cheque y su movimiento; si no, se anula (anula su movimiento).
     *  - ANULADO / RECHAZADO → el cheque ya se resolvió: se conserva como historia y se desvincula del pago
     *    (la fila de pago_medio ya se borró), permitiendo revertir el pago.
     *  - ENTREGADO / COBRADO → cheque entregado/cobrado: lanza error (hay que resolverlo primero desde Cheques).
     * No abre ni cierra la conexión.
     */
    void revertirDePago(Connection conn, long chpid, boolean eliminando) throws SQLException;
}
