package com.MiSistema.Services;

import com.MiSistema.Modelos.Documento;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Documento.CuotaPendienteDto;
import com.MiSistema.ModelsDto.Documento.DocumentoListDto;
import com.MiSistema.ModelsDto.Filter.DefaultFilter;
import org.springframework.http.ResponseEntity;

import java.sql.Connection;
import java.sql.SQLException;

public interface DocumentoService {
    ResponseEntity<DefaultResponse<DocumentoListDto>> list(DefaultFilter filtro);
    ResponseEntity<DefaultResponse<Documento>> getById(long id);
    ResponseEntity<DefaultResponse<Documento>> insert(Documento documento);
    ResponseEntity<DefaultResponse<String>> anular(long id, String motivo);

    /** Cuotas pendientes de cobro (saldo > 0) de un cliente, para el módulo de Cobros. */
    ResponseEntity<DefaultResponse<CuotaPendienteDto>> cuotasPendientes(long cliid);

    /**
     * Aplica un cobro a una cuota: descuenta {@code importe} de su saldo y la marca PAGADA cuando
     * llega a 0. Participa de la transacción del recibo (dueño de documento_cuota es DocumentoImpl).
     */
    void aplicarCobro(Connection conn, long dcuid, double importe) throws SQLException;

    /** Revierte un cobro sobre una cuota (al anular el recibo): devuelve el saldo y la deja PENDIENTE. */
    void revertirCobro(Connection conn, long dcuid, double importe) throws SQLException;
}
