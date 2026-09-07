package com.MiSistema.Services;

import com.MiSistema.Modelos.Efectivo;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Filter.DefaultFilter;
import org.springframework.http.ResponseEntity;

import java.sql.Connection;
import java.sql.SQLException;

/** Libro de efectivo genérico (caja/tesorería). Es dueño de la tabla public.efectivo. */
public interface EfectivoService {
    /** Listado (filtra por concepto/origen; para consulta desde el front). */
    ResponseEntity<DefaultResponse<Efectivo>> list(DefaultFilter filtro);

    /**
     * Registra un asiento de efectivo dentro de la transacción del llamador y devuelve el efid.
     * No abre ni cierra la conexión. Es el punto autorizado para crear efectivo desde otro dominio.
     */
    long registrarInterno(Connection conn, Efectivo e) throws SQLException;

    /** Anula un asiento de efectivo (efestado = ANULADO) dentro de la transacción del llamador. */
    void anularInterno(Connection conn, long efid) throws SQLException;

    /** Borra físicamente un asiento de efectivo dentro de la transacción del llamador (al eliminar su origen). */
    void eliminarInterno(Connection conn, long efid) throws SQLException;
}
