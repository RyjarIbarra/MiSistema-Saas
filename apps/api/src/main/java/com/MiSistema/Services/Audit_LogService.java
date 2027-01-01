package com.MiSistema.Services;

import com.MiSistema.ModelsDto.Audit.AuditLogDto;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Filter.DefaultFilter;
import org.springframework.http.ResponseEntity;

import java.sql.Connection;
import java.sql.SQLException;

public interface Audit_LogService {

    /**
     * Registra una acción en el historial (audit_log) dentro de la transacción del llamador.
     * El usuario se toma del contexto de seguridad. {@code modulo} y {@code descripcion} se guardan
     * en new_data para mostrarlos en la grilla del Historial.
     */
    void registrar(Connection conn, String accion, String entityType, Long entityId,
                   String modulo, String descripcion) throws SQLException;

    /** Lista del historial para la grilla (más reciente primero). */
    ResponseEntity<DefaultResponse<AuditLogDto>> list(DefaultFilter filtro);
}
