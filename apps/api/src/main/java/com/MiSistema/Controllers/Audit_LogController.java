package com.MiSistema.Controllers;

import com.MiSistema.ModelsDto.Audit.AuditLogDto;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Filter.DefaultFilter;
import com.MiSistema.Services.Audit_LogService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@CrossOrigin
@RestController
@RequestMapping("/audit")
@RequiredArgsConstructor
public class Audit_LogController {

    private final Audit_LogService auditLogService;

    @PostMapping("/list")
    public ResponseEntity<DefaultResponse<AuditLogDto>> list(@RequestBody DefaultFilter filtro) {
        return auditLogService.list(filtro);
    }
}
