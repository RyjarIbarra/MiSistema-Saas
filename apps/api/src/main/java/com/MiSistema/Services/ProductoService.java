package com.MiSistema.Services;

import com.MiSistema.Modelos.Producto;
import com.MiSistema.ModelsDto.DefaultResponse;
import com.MiSistema.ModelsDto.Filter.VStockDetalladoFilter;
import com.MiSistema.ModelsDto.Venta.VentaPrecioProductoDto;
import com.MiSistema.ModelsDto.Venta.VentaPrecioProductoRequestDto;
import com.MiSistema.ModelsDto.View.ModalProducto;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;

public interface ProductoService extends DefaultService<Producto> {
    ResponseEntity<DefaultResponse<ModalProducto>> listModalProducto(VStockDetalladoFilter filtro);
    ResponseEntity<DefaultResponse<VentaPrecioProductoDto>> precioVenta(VentaPrecioProductoRequestDto request);

    /**
     * Actualiza el costeo del producto tras confirmar una compra: fija `costo_ultimo`
     * y recalcula `costo_promedio` (CMP) ponderando el stock previo con lo comprado.
     * Se ejecuta dentro de la transacción de la compra (recibe la Connection) y ANTES
     * de mover el stock, para que el CMP use el stock previo a la compra.
     */
    void actualizarCostoPorCompra(Connection conn, long proid, BigDecimal cantidadComprada, BigDecimal costoCompra) throws SQLException;

    /** Costo promedio ponderado actual del producto (para valorizar salidas/ajustes). Nunca null. */
    BigDecimal costoPromedioActual(Connection conn, long proid) throws SQLException;
}
