package com.MiSistema.ModelsDto.Audit;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/** Fila del Historial del Sistema (audit_log) lista para la grilla del front. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class AuditLogDto {
    private long logId;
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime fecha;   // created_at
    private String usuario;        // username resuelto desde LicenciasMS (user_id)
    private String modulo;         // new_data->>'modulo' (ej. Facturación)
    private String accion;         // EMITIR / ANULAR / ...
    private String descripcion;    // new_data->>'descripcion'
}
