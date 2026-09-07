package com.MiSistemaReport.ModelsDto.Report.Banco;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Fila del Libro de Movimientos Bancarios (un movimiento). Valores ya formateados por moneda. */
@AllArgsConstructor
@NoArgsConstructor
@Data
public class LibroMovimientoFilaDto {
    private String fecha;        // dd/MM/yyyy
    private String referencia;   // mbarefext (referencia externa del movimiento)
    private String tipo;         // tmodescri
    private String concepto;     // mbaconcepto (+ contraparte si hay)
    private String debito;       // egresos (tmosigno -1); vacío si no aplica
    private String credito;      // ingresos (tmosigno +1); vacío si no aplica
    private String saldo;        // saldo acumulado tras el movimiento
}
