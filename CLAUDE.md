# CLAUDE.md — MiSistemaSaas

Guía para trabajar en **MiSistemaSaas** con Claude Code. Es el punto de entrada: qué es el
software, cómo está organizado, dónde vive cada cosa y las reglas a respetar. Los detalles
finos de cada capa están en los CLAUDE.md de `apps/web` y `apps/api` (enlazados abajo).

> **Mantener este archivo vivo.** A medida que se desarrollan módulos o se toman decisiones
> de diseño, actualizar este documento (sobre todo el *Mapa de módulos* y el *Registro de
> cambios* al final). Si algo acá contradice al código, gana el código: corregir el doc.

## Qué es

MiSistemaSaas es un **sistema de facturación / punto de venta (PDV) multi-tenant** para
Paraguay, con **facturación electrónica (SIFEN)**. Un mismo despliegue atiende a varios
clientes (tenants), cada uno con su **propia base de datos**. Idioma del producto y del
código: **español**.

Dominio paraguayo: montos en **guaraníes (PYG)** sin decimales (otras monedas con 2),
**RUC** con dígito verificador, **timbrado** (autorización de la DNIT para emitir
comprobantes), tipos de documento tributarios, y receptores/contribuyentes según SIFEN.

## Arquitectura

Tres apps desplegables + dos Postgres, orquestadas con un solo `docker-compose.yml`:

```
MiSistemaSaas/
├── apps/
│   ├── web/       # Frontend vanilla (HTML/CSS/JS ES modules) + nginx — único puerto expuesto
│   ├── api/       # Spring Boot (JDBC manual) — CRUD, auth, negocio (context-path /pdv, 9095)
│   └── reports/   # Spring Boot + JasperReports — solo lectura + PDFs (context-path /report, 9096)
├── docker-compose.yml   # web + api + reports + db-admin + db-clientes
├── .env / .env.example  # credenciales de las bases; .env NO se commitea
├── README.md            # puesta en marcha, puertos, restaurar dumps (leer para operar)
└── CLAUDE.md            # este archivo
```

### Multi-tenant (clave del sistema)

- **`db-admin` → base `LicenciasMS`**: base central del administrador. Tablas `licencias`,
  `usuarios`, y el menú (`modulo`, `system_option`, `plan`, `plan_system_option`). `api` y
  `reports` se conectan **siempre acá primero** vía `ConnectionU`.
- **`db-clientes` → una base por tenant**: los datos de cada cliente (productos, ventas,
  compras, bancos, etc.). En cada request el backend lee de `licencias` el
  `db_host/port/user/password` del tenant (resuelto por el **JWT**, que lleva el `db_name`)
  y abre un pool a esa base vía `DataSourceManager`.
- El **menú es data-driven**: se arma desde `LicenciasMS` (módulo → opción → plan) y el
  front lo pinta; para agregar una opción se inserta en `system_option`, no se toca el front.

### El administrador es un proyecto aparte y COMPARTIDO

La gestión de licencias, planes, módulos y **la creación de las bases de los tenants** viven
en **`FacturAdmin`** (repo separado, `/Users/macbookpro/Documents/FacturAdmin`). Es un
administrador **multi-SaaS**: gestiona MiSistemaSaas (`FACTUR`) y ContaPlusSaas (`CONTA`) con
el mismo panel y la misma `LicenciasMS` (concepto **Sistema**).

> ⚠️ **Fuente de verdad del schema de un tenant nuevo: `FacturAdmin/.../Connection/SCHEMA_SQL.java`**
> (método `SCHEMA_SQL_QUERY()` = `parteBase + parteCheques + parteConciliacion + parteOrdenPago
> + parteCompras`). Es lo que se ejecuta al crear la base de un cliente. En este repo hay una
> copia base de referencia en `apps/api/src/main/resources/ScriptCreateBase.txt`, pero **al
> agregar/alterar tablas del tenant hay que editar `SCHEMA_SQL.java` en FacturAdmin** (idempotente,
> con `IF NOT EXISTS` y migraciones `DO $BODY$`), o los tenants nuevos no tendrán el cambio.

## Mapa de módulos

Un `Controller` → `Service` (interfaz) → `Impl` por dominio (ver `apps/api`). Agrupados por
área funcional:

| Área | Módulos / Controllers |
|---|---|
| **Facturación / Ventas** | `Documento` (venta), `Pedido` (pedido de venta → se factura), `Timbrado`, `TipoDocumento`, `Moneda`, `TipoPrecio`, `Caja` |
| **Clientes** | `Clientes`, `Recibo` (Cobros: cobra cuotas de crédito; medios de pago en `recibo_medio`) |
| **Tesorería** | `Efectivo` (libro de efectivo genérico multi-uso: `origen`+`id_referencia`+`tipo`) |
| **Productos / Stock** | `Producto`, `Precio_Producto`, `Categoria`, `Familia`, `Marca`, `Ubicacion`, `UnidadMedida`, `Deposito`, `MovimientoStock`, `AjusteStock` |
| **Proveedores / Compras** | `Proveedor`, `Compra` (cabecera + `compra_detalle`; a crédito genera `compra_cuota`), `Pago` (Pagos: paga cuotas de compra; medios en `pago_medio`) |
| **Bancos** | `Banco`, `CuentaBancaria`, `Chequera`, `ChequePropio`, `ChequeTercero`, `MovimientoBancario`, `TipoMovimiento`, `Conciliacion` (+ `Extracto`), `OrdenPago` |
| **Configuración** | `EmpresaConfiguracion`, `Sucursal`, `Timbrado`, `Moneda`, `TipoPrecio` |
| **Seguridad / plataforma** | `Auth`, `Usuarios`, `Access`, `Menu`, `Options` |

Front: cada opción de menú es una carpeta `apps/web/form/<area>/<opcion>/` con su `.html` y
`.js`. El shell (`menu.html` + `js/menu.js`) carga cada página en un `<iframe>`.

## Convenciones (obligatorias)

- **Frontend** → ver [`apps/web/CLAUDE.md`](apps/web/CLAUDE.md): iconos de grilla en **SVG**
  (nunca emoji/Font Awesome), fechas con `formatearFecha` (`dd/MM/yyyy`), importes como
  `type="text"` con `data-importe` y formato por moneda, cards de alto fijo con `100vh`.
- **Backend** → ver [`apps/api/CLAUDE.md`](apps/api/CLAUDE.md): cada `*Impl` es dueño de sus
  tablas; el acceso entre dominios es por **inyección del `Service`** del otro dominio (no se
  tocan tablas ajenas); transacciones a mano pasando la `Connection`; respuestas con
  `ResponseBuilder`/`DefaultResponse`; JDBC manual (sin JPA).
- **Estados en grilla**: texto plano, sin badges de color (decisión reciente en Compras).

## Cómo ejecutar

Detalle completo en [`README.md`](README.md). Resumen:

- **Docker (todo junto):** `docker compose up -d --build` → http://localhost
- **Dev (IntelliJ):** correr `api` (9095) y `reports` (9096) contra las bases del compose;
  servir `apps/web` con un estático (Live Server / `python3 -m http.server`). `apiService.js`
  detecta el entorno: en dev pega a `http://localhost:9095/pdv/`, en Docker usa rutas
  relativas `/pdv/` (nginx, mismo origen, sin CORS).
- **Bases**: se restauran a mano desde dumps (ver README, sección *Restaurar bases*). Los
  tenants en `licencias` deben tener `db_host = 'db-clientes'` dentro de Docker.

## Notas / decisiones conocidas

- **JWT `SECRET_KEY` duplicado** en `apps/api/.../Config/JwtService.java` y
  `apps/reports/.../Config/JwtService.java`: si cambia, tocar **los dos**.
- **`fact` (facturación electrónica, `localhost:9097/fact/...`)** es una API aparte, fuera de
  este compose; funciona independiente.
- **Costos**: el costo se captura y guarda **por línea de compra** (`compra_detalle.cdcosto`,
  `NUMERIC(18,4)`, IVA incluido) pero **no** se sube al maestro `producto` al confirmar la
  compra (no hay último costo ni costo promedio). El stock se lleva **solo en cantidades**,
  sin valorizar. Es diseño actual, no un archivo faltante.

## Registro de cambios (bitácora de desarrollo)

Anotar acá los hitos a medida que avanzamos (lo más nuevo arriba):

- **Cajas por usuario + tope por licencia (Config → Cajas / Facturación Venta)**: cada caja (= establecimiento +
  punto de expedición) se puede **asignar a un usuario** y la venta **fuerza** la caja del usuario logueado.
  - **Caja ↔ Usuario**: `caja.caj_usuario_id` (tenant; guarda `LicenciasMS.usuarios.id_usuario`, sin FK cross-DB)
    + índice único `uq_caja_usuario` → **1 usuario ↔ 1 caja**. En Config → Datos Maestros → pestaña **Cajas** se
    asigna el usuario (select poblado desde `/usu/list`), con columna Usuario en la grilla. `CajaImpl.insert/update`
    persisten y validan el duplicado.
  - **Venta forzada**: `GET /caja/mia` (`CajaImpl.miCaja`, resuelve `user_id` vía `SecurityUtils` = `id_usuario`
    de LicenciasMS) devuelve la caja del logueado. `venta.js` fija la Sucursal al establecimiento de esa caja
    (bloquea el select) y `timbradoDisponible` exige además el **punto de expedición** de la caja → el timbrado
    (y por ende `docestab`/`docpunexp`) sale de la caja del usuario. Sin caja asignada: fallback al comportamiento
    anterior (por sucursal).
  - **Tope por licencia**: columna `licencias.max_cajas` (LicenciasMS; null/≤0 = ilimitado). `CajaImpl.insert`
    lee el `max_cajas` de la licencia del usuario (vía `ConnectionU`) y cuenta las cajas del tenant; bloquea al
    llegar al tope. En **FacturAdmin**: `Licencias`/`LicenciasImpl` (insert/update/select) manejan `max_cajas`;
    el form (`new-license.html`) tiene el campo **"Máx. cajas"** y ahora funciona **en modo edición** (botón
    **Editar** por fila en la grilla de licencias → `new-license.html?id=` → precarga la licencia vía `getById`
    y guarda con `PUT /lic/update`; la BD del tenant no se toca en edición).

- **Pagos a proveedores (Proveedores → Pagos) — espejo de Cobros (EN CURSO)**: cuentas por pagar por cuotas.
  - **Fase 1 (hecha)**: tabla `compra_cuota` (espejo de `documento_cuota`) + columnas `compcuotas`/`compentrega`
    en `compra`. Al **confirmar** una compra a CREDITO, `CompraImpl.generarCuotasCredito` reparte
    `comptotal - compentrega` en N cuotas mensuales (entrega = cuota 0). `CompraService.cuotasPendientes(prvid)`
    (`GET /compra/cuotasPendientes?prvid=`, DTO `CuotaCompraPendienteDto`), `aplicarPago`/`revertirPago`.
    Nueva Compra captura cuotas + entrega (visibles solo con CREDITO). Anular una compra bloquea si hay cuotas
    con pagos y anula las pendientes.
  - **Fase 2 (hecha)**: tablas `pago`/`pago_detalle`/`pago_medio` (espejo de `recibo`/`recibo_detalle`/
    `recibo_medio`). `Pago`/`PagoImpl`/`PagoController` (`/pago/...`) replican `Recibo`: al emitir aplica el pago a
    cada cuota (`compraService.aplicarPago`) y crea los medios **en salida** — EFECTIVO (efectivo `EGRESO`, origen
    `PAGO`), TRANSFERENCIA (movimiento `TRE` egreso, origen `PAGO`, con referencia/contraparte), CHEQUE
    (**cheque propio emitido** vía `ChequePropioService.emitirInterno` — nuevo, junto con `anularInterno`/
    `eliminarInterno`). Anular/modificar/eliminar revierten (cuotas + instrumentos), borrando `pago_medio` antes
    de los instrumentos. El cheque propio se revierte por estado vía `ChequePropioService.revertirDePago(conn,
    chpid, eliminando)` (espejo de `revertirDeCobro`): **EMITIDO** → borra/anula con su movimiento; **ANULADO/
    RECHAZADO** → se conserva como historia y se desvincula (permite revertir el pago); **ENTREGADO/COBRADO** →
    bloquea pidiendo resolver el cheque primero. Front `form/proveedores/pagos/` (`listapagos` + `nuevopago`, espejo de Cobros): elegís
    proveedor (`ModalProveedor`), ves sus cuotas pendientes (`cuotasPendientesCompra`), seleccionás cuáles pagar y en
    el modal *Detalle de pago* repartís el total en medios; el cheque usa **cheque propio** (elegís chequera — de la
    que sale la cuenta y el nº — fecha de emisión y diferido). Menú: opción **"Pagos"** (`PRV003`) en Proveedores.
  - **Fase 3 (hecha)**: reporte **Estado de Cuenta de Proveedores** (espejo del de Clientes): app `reports`
    `POST /proveedor/report/estado-cuenta/pdf` (`ProveedorReporteImpl`, DTOs `EstadoCuentaProveedorRequest`/
    `EstadoCuentaProveedorFilaDto`), jrxml `reports/Proveedor/proveedor_estado_cuenta.jrxml` (validado en
    `JrxmlCompileTest`). Lee `compra_cuota ⋈ proveedor` (⋈ `tipo_documento` para la descripción), filtros proveedor
    (opcional), rango de vencimiento y "solo pendientes", con **corte por proveedor**. Front `form/proveedores/reportes/`
    (mismo patrón que `cliente/reportes`, buscador `ModalProveedor`) + opción de menú **"Reportes"** (`PRV004`).

- **Componente reutilizable `DetalleCredito`**: el modal *Condiciones de Crédito* (cantidad de cuotas +
  entrega inicial + saldo financiado) se extrajo a `form/componente/DetalleCredito.js` (misma mecánica que
  `DetalleCobro`/`DetallePago`: inyecta su HTML, valida cuotas≥1 y entrega 0..total, y devuelve
  `onConfirmar({ cuotas, entrega, observacion })`). Se usa **igual en Venta y Compra a crédito**:
  `nuevacompra.js` (`entidadLabel:"Proveedor"`) y `venta.js` (`entidadLabel:"Cliente"`) abren el mismo
  componente al guardar/emitir en CREDITO; se quitó el `#creditoModal` inline de `venta.html` y su cableado.
  Venta arma el payload con `doccuotas`/`docentrega`; Compra escribe `compcuotas`/`compentrega` y confirma.

- **Componentes reutilizables `DetalleCobro` / `DetallePago`**: el modal de *Detalle de cobro* (medios
  efectivo/transferencia/cheque de tercero) y el de *Detalle de pago* (efectivo egreso/transferencia egreso/
  **cheque propio**) se extrajeron a componentes en `form/componente/DetalleCobro.js` y `DetallePago.js`
  (clases que **inyectan su propio HTML** en `document.body`, patrón de `ModalProveedor`). API:
  `new DetalleCobro().abrir({ total, moneda, subtitulo, conceptoDefault, contraparteDefault, onConfirmar })`
  donde `onConfirmar(medios)` recibe el array de medios (el caller arma el body y decide qué hacer). `nuevocobro`
  y `nuevopago` ya no tienen el modal inline: instancian el componente y en Cobrar/Pagar llaman `abrir(...)`.
  - **Venta a contado (hecho)**: al emitir una venta de mercadería a **CONTADO**, `venta.js` abre `DetalleCobro`
    (medios obligatorios que cubran el total) y manda `medios` en el payload. `DocumentoImpl.crearMediosContado`
    (en la transacción de la emisión) crea los instrumentos **sin recibo ni cuota** — efectivo INGRESO (origen
    `VENTA`), movimiento `TRR` (origen `COBRANZA`), cheque de tercero en CARTERA — y una fila por medio en la
    tabla nueva **`documento_medio`** (espejo de `recibo_medio`, FK documento). Al **anular** la venta,
    `revertirMediosContado` los revierte (movimiento anula, efectivo anula, cheque `revertirDeCobro`). El ciclo
    `DocumentoImpl → ChequeTerceroService → (@Lazy) ReciboService → DocumentoService` lo rompe el `@Lazy` ya
    existente.
  - **Compra a contado (hecho)**: al **confirmar** una compra a **CONTADO**, `nuevacompra.js` abre `DetallePago`
    (cheque propio) y envía los `medios` en el body del `confirmar` (que ahora recibe `List<CompraMedio>`).
    `CompraImpl.crearMediosContado` (en la transacción de la confirmación) crea los instrumentos en salida —
    efectivo EGRESO (origen `COMPRA`), movimiento `TRE` (origen `PAGO`), **cheque propio emitido** — y una fila
    por medio en **`compra_medio`** (espejo de `pago_medio`, FK compra). Al **anular** la compra confirmada,
    `revertirMediosContado` los revierte (movimiento anula, efectivo anula, cheque propio `revertirDePago`).
    Endpoint `PUT /compra/confirmar?id&usu` ahora acepta `@RequestBody(required=false) List<CompraMedio>`
    (crédito manda `[]`).

- **Modificar/eliminar movimiento manual (Bancos → Libro de Movimientos)**: un movimiento de origen
  **MANUAL** ahora se puede **modificar** y **eliminar** desde el libro, siempre que **no esté conciliado**
  (y para modificar, que esté VIGENTE). Backend `MovimientoBancario`: `actualizar` (`PUT /movimiento-bancario/actualizar`,
  UPDATE de tipo/fecha/importe/concepto/refext/contraparte/obs sobre `mbaorigen='MANUAL' AND mbaestado='VIGENTE'`)
  y `eliminar` (`DELETE /movimiento-bancario/eliminar?id=`, borrado físico); ambos validan origen MANUAL y que no
  exista `conciliacion_vinculo` (helper `estaConciliado`). Los generados por instrumentos (cheques, órdenes,
  cobranzas) y los TRASPASO no se editan/borran desde el libro (solo se anulan / se gestionan en su módulo).
  Front `form/bancos/libro`: cada fila tiene **Ver** (modal de detalle de solo lectura, incluye motivo/fecha de
  anulación si aplica); las filas MANUAL vigentes además tienen Editar (reusa el modal con prefill desde la caché)
  y Eliminar (`confirmDelete`). El modal cambia el título a "Modificar Movimiento" y `movGuardar` bifurca a
  `actualizar`. Se quitó el botón **Anular** del libro (el endpoint `anular` sigue en el backend, sin uso desde acá).

- **Reporte Libro de Movimientos (Bancos → Reportes)**: primer reporte del módulo Bancos.
  Lista los movimientos **VIGENTES** de **una cuenta** (obligatoria) con rango de fechas opcional, en
  formato **libro banco**: fila de **Saldo anterior** (saldo inicial de la cuenta + movimientos previos
  al "desde"), columnas **Débito / Crédito / Saldo acumulado** por movimiento (orden cronológico
  `mbafecha, mbanumero`) y totales al pie (débitos, créditos, saldo final). El signo sale de
  `tipo_movimiento.tmosigno` (+1 crédito / −1 débito), misma lógica que la vista `v_saldo_cuenta`.
  Backend `reports`: `POST /banco/report/libro-movimiento/pdf` (`BancoReporteImpl.generarLibroMovimientoPdf`,
  DTOs `Banco/LibroMovimientoRequest`/`LibroMovimientoFilaDto`, importes formateados por moneda),
  jrxml `reports/Banco/banco_libro_movimiento.jrxml` (validado en `JrxmlCompileTest`). Las columnas son
  Fecha · **Referencia** (`mbarefext`, reemplaza al Nº correlativo por ser más informativa) · Tipo
  (`tmodescri`) · Concepto (+ contraparte) · Débito · Crédito · Saldo. La grilla del Libro
  (`form/bancos/libro.html`/`.js`) también muestra **Referencia** en lugar del Nº. El encabezado del PDF
  trae los datos de la empresa desde `empresa_configuracion` (razón social + **RUC con DV**, `ruc`-`dv_ruc`).
  Front nuevo
  `form/bancos/reportes/` (mismo patrón que `cliente/reportes`: catálogo + detalle con visor PDF; el
  filtro de cuenta es un `<select>` poblado desde `listCuentaBancaria`). Menú: opción **"Reportes"**
  (`BANK009`, módulo Banco) en `system_option` de LicenciasMS, ligada al plan 1.

- **Detalle de cobro + medios de pago (Cobros ↔ Bancos ↔ Efectivo)**: al **Cobrar** se abre una ventana
  de *Detalle de cobro* que reparte el total en varias **formas de pago** (split): **Efectivo**,
  **Transferencia** (elige cuenta bancaria) y **Cheque de tercero** (banco, número, librador, fechas,
  diferido). Tablas nuevas: `efectivo` (libro de efectivo **genérico multi-uso**: `eforigen`+`efidref`+
  `eftipo` INGRESO/EGRESO, para todo el sistema — dominio `Efectivo`/`EfectivoService.registrarInterno`)
  y `recibo_medio` (una fila por forma, enlazada a su instrumento `rmmbaid`/`rmchtid`/`rmefid`). Al emitir,
  `ReciboImpl` crea **en la misma transacción**: movimiento bancario de ingreso (`registrarInterno`, tipo
  `TRR`, origen `COBRANZA`), cheque de tercero en CARTERA (`ChequeTerceroService.recibirInterno` — nuevo),
  y asiento de efectivo. Valida que los medios sumen el total; `recformapago` pasa a `EFECTIVO`/`TRANSFERENCIA`/
  `CHEQUE`/**`MIXTO`**. Al **anular/modificar/eliminar** el recibo se revierten los instrumentos
  (`revertirMedios`: `movimiento.anularInterno`, `cheque.eliminarInterno` si sigue en cartera, `efectivo.anularInterno`).
  DDL en `FacturAdmin/SCHEMA_SQL.java`. *(Pendiente: al modificar hay que re-cargar los medios; la vista de un
  recibo emitido aún no muestra el desglose de medios.)*
  - **Devolución de cheque revierte el cobro (nuevo)**: al **devolver** un cheque de tercero desde la pantalla
    de Cheques (`ChequeTerceroImpl.devolver`, ahora transaccional), si ese cheque provino de un cobro se
    **revierte el recibo completo** en la misma transacción vía `ReciboService.revertirPorChequeDevuelto(conn,
    chtid)`: devuelve el saldo a las cuotas (quedan PENDIENTES), anula los **demás** instrumentos del recibo
    (movimiento bancario / efectivo) y deja el recibo `ANULADO`; el cheque que se devuelve queda `DEVUELTO`
    (no se borra). Como el recibo queda ANULADO, **eliminar** ese cobro después ya no falla. El ciclo
    `ReciboImpl → ChequeTerceroService → ReciboService` se rompe con `@Lazy` en `ChequeTerceroImpl`, copiado al
    parámetro del constructor por `apps/api/lombok.config` (`lombok.copyableAnnotations += ...Lazy`). ⚠️ Si el
    recibo era **MIXTO**, la reversión también anula el efectivo/transferencia recibidos (no hay mapeo
    medio→cuota, se revierte el recibo entero). Depositar/endosar un cheque **no** revierte el cobro.
  - **Revertir cobro con cheque fuera de cartera (nuevo)**: al anular/modificar/eliminar un cobro, el cheque
    de tercero se maneja por estado vía `ChequeTerceroService.revertirDeCobro(conn, chtid)` (reemplaza a
    `eliminarInterno` en `ReciboImpl.revertirMedios`/`revertirMediosExcepto`): **CARTERA** → se borra;
    **DEVUELTO/RECHAZADO** (el cheque falló) → se **conserva como historia** y se desvincula del cobro,
    permitiendo eliminar/anular el cobro; **DEPOSITADO/ACREDITADO/ENDOSADO** (plata en curso) → **bloquea**
    con mensaje pidiendo resolver primero el cheque. Resuelve el caso "deposité y rechacé el cheque, y no me
    dejaba eliminar el cobro".

- **Módulo de Cobros (Clientes → Cobros)**: recibo de cobro de **cuotas de crédito**. Tablas
  `recibo` + `recibo_detalle` (DDL en `FacturAdmin/SCHEMA_SQL.java`, forma de pago
  EFECTIVO/CHEQUE/TRANSFERENCIA). El recibo se identifica **solo por `recnrocobro`** (nº de cobro visible,
  autoincremental por `calcularSiguienteNumeroCobro` o el que se ingrese); se eliminaron el correlativo
  interno `recnumero`/`recejercicio`, su UNIQUE `recibo_correl` y la función `fn_recibo_siguiente_numero`
  (migración idempotente en SCHEMA_SQL; la grilla muestra solo la columna Nº Cobro). Backend
  `Recibo`/`ReciboImpl`/`ReciboController`; al **emitir** aplica el cobro a cada cuota vía
  `DocumentoService.aplicarCobro(conn, dcuid, importe)` (baja `dcusaldo`, marca `PAGADA` al llegar a
  0) y al **anular** revierte con `revertirCobro` — todo en la misma transacción (documento_cuota es
  dominio de `DocumentoImpl`). Las cuotas pendientes se leen con `DocumentoService.cuotasPendientes(cliid)`
  (`GET /documento/cuotasPendientes?cliid=`, DTO `CuotaPendienteDto`). Front en `form/cliente/cobros/`
  (`listacobros` + `nuevocobro`): elegís cliente (`ModalCliente`), ves sus cuotas pendientes,
  seleccionás cuáles cobrar con importe editable (tope = saldo) y forma de pago. Un recibo EMITIDO
  se puede **modificar** (`actualizar`: revierte los cobros previos y reaplica el nuevo detalle) y
  **eliminar** (`eliminar`: revierte y borra); ambos atómicos. En edición el tope de cada cuota es
  `saldo + lo ya cobrado por ese recibo`, y las cuotas del recibo vienen preseleccionadas. Menú: opción
  **"Cobros"** en el módulo Clientes (debajo de "Lista de Clientes"). Pendiente: **recibo PDF**
  (reimpresión) en la app `reports`.

- **Reporte Estado de Cuenta (Clientes → Reportes)**: nuevo reporte que lista las **cuotas** de las
  facturas a crédito de un cliente (`documento_cuota ⋈ documento`), con Monto, Saldo y Estado, y
  totales al pie. Backend `reports`: `POST /cliente/report/estado-cuenta/pdf`
  (`ClienteReporteImpl.generarEstadoCuentaPdf`, DTOs `EstadoCuentaRequest`/`EstadoCuentaFilaDto`),
  jrxml `reports/Cliente/cliente_estado_cuenta.jrxml`. Filtros: cliente (**opcional**, buscador con
  `ModalCliente`; vacío = todos), "solo pendientes" y rango de vencimiento. El reporte hace **corte
  por cliente** (group header con RUC + nombre) cuando se listan varios. Además se **rediseñó la pantalla
  `cliente/reportes`** al estilo nuevo de Productos (secciones Parámetros/Vista con botón para
  ocultar parámetros, `btn-reporte-volver`/`reportes-footer-actions`). Los PDF de este reporte usan
  la **zona de paginado "Pagina X / N"**, la **fecha de generación** (arriba a la derecha) y el
  **título** con el mismo estilo que los reportes de Productos. Validado en `JrxmlCompileTest`.

- **Cuotas de facturas a crédito**: nueva tabla `documento_cuota` (DDL en `FacturAdmin/SCHEMA_SQL.java`).
  Al **emitir** una venta a crédito (`doccondvta='R'` con `doccuotas>0`), `DocumentoImpl.generarCuotasCredito`
  reparte el **saldo financiado** (`doctotal - docentrega`) en N cuotas **mensuales** desde la fecha de
  emisión; la última cuota absorbe el redondeo (entera en PYG, 2 decimales en otras monedas). La
  **entrega inicial** se guarda como **cuota 0** (vence en la fecha de emisión) para poder emitir su
  recibo; así la suma de las cuotas 0..N = total del documento. `dcusaldo`
  arranca igual a `dcumonto` (base para cuentas por cobrar). Cada cuota **denormaliza** datos de la
  factura para recibos/reportes: `dcunrofactura` (nº completo `001-001-0001258`), `dcufecfactura`,
  `dcumoneda` y `dcucantcuotas` (total de cuotas, para mostrar "1/1" = `dcunumero/dcucantcuotas`). El front (modal de crédito) manda `docentrega`
  (entrega inicial); `Documento.docentrega` es transitorio (no se persiste en `documento`). `getById`
  devuelve las cuotas (`documento.cuotas`).

- **Módulo de Pedidos (venta)**: pedido de venta **interno** (sin timbrado, numeración propia
  `pednumero`/`pedejercicio` vía `fn_pedido_siguiente_numero`) que luego se factura. **No mueve
  stock** (el stock se descuenta al emitir la factura). Backend `Pedido`/`PedidoDetalle` +
  `PedidoService`/`PedidoImpl`/`PedidoController` (patrón de Compras; resuelve/crea cliente por RUC
  vía `ClienteService`). Estados `PENDIENTE`/`FACTURADO`/`ANULADO`. Front en
  `form/facturacion/pedidos/` (`listapedidos` + `nuevopedido`), que **replica Facturación Venta**
  (modales con flechas/Enter/selección de única fila, RUC vacío→modal, foco en fecha al entrar, foco
  a Condición al elegir cliente, select de depósito según Config. Empresa, Enter en Agregar).
  **Facturar**: en la lista, "Facturar" abre `venta.html?pedido=<id>`; Venta precarga
  cliente/ítems/moneda/depósito y al **emitir** envía `docpedid` → `DocumentoImpl` marca el pedido
  como FACTURADO y lo enlaza al documento (`peddocid`) **en la misma transacción** (atómico, evita
  doble factura). DDL de `pedido`/`pedido_detalle` + función en `FacturAdmin/SCHEMA_SQL.java`. Menú:
  una sola opción **"Pedidos"** en `system_option` (módulo Facturación) → lista; el alta se hace con
  el botón "Nuevo Pedido" de la lista (mismo criterio que Compras). Fallback en `routes.js`.

- **Depósito por defecto en venta (Configuración → Empresa)**: nueva pestaña *Configuración
  Operativa* con un select de **depósito por defecto** y el tilde *Utilizar por defecto en venta*
  (`empresa_configuracion.deposito_default_id` + `usar_deposito_default_venta`, DDL en
  `FacturAdmin/SCHEMA_SQL.java`, migración idempotente). En **Facturación Venta** el depósito se
  resuelve así: si la empresa lo fuerza (tilde activo + depósito seteado) la venta lo usa y el
  select queda oculto; si no, se muestra el select para elegir por venta. El backend resuelve el
  depósito del movimiento de stock con `EmpresaConfiguracionService.depositoVentaDefault(conn)` →
  `docdepid` (campo transitorio del request, no se persiste) → primer depósito (fallback). El modal
  de búsqueda de producto en venta usa el depósito efectivo en vez del `1` fijo.

- **Reportes de costos y márgenes (Productos → Reportes)**: dos reportes nuevos en la app
  `reports` (`/producto/report/costos/pdf` y `/margenes/pdf`): *Inventario Valorizado*
  (nombre visible; internamente sigue siendo `costos`/`producto_costos.jrxml`: último costo,
  CMP, valorización = stock×CMP + total) y *Márgenes de Ganancia* (precio de venta por
  tipo de precio + moneda vs CMP → margen $ y %). jrxml en `resources/reports/Producto/`. En
  el front se agregaron los dos tiles + filtros de tipo de precio/moneda, y se **rediseñaron
  las tarjetas** de reportes (`.reporte-tile` en `css/style.css`). Se sumó también
  *Movimientos de Stock* (`/producto/report/movimientos/pdf`, jrxml horizontal): entradas/salidas
  por producto, depósito, origen (Compra/Venta/Ajuste), rango de fechas y tipo, con costo
  unit./total. Importes formateados en el backend por moneda (PYG sin decimales, `7.500`;
  separador de miles `.` y decimal `,`). El Excel sigue siendo placeholder.
  Los listados *Resumido* y *Detallado* se unificaron en un solo tile **Listado de Productos**
  con un select Resumido/Detallado que elige el endpoint (`/general/pdf` o `/detalle/pdf`).

- **Costeo de inventario (en curso)**: `movimiento_stock` es la fuente de verdad del costo
  (columnas `costo_unitario`/`costo_total`, valorización por movimiento y por depósito).
  Compras valoriza con el `cdcosto` real; Ajustes al CMP actual. `producto.costo_ultimo` y
  `producto.costo_promedio` (CMP global) quedan como **caché** de lectura, actualizados al
  confirmar una compra (`ProductoImpl.actualizarCostoPorCompra`, llamado por `CompraImpl`
  antes de mover stock). DDL en `FacturAdmin/SCHEMA_SQL.java` (producto + movimiento_stock).
  - **Costo en Ajuste de Stock (nuevo)**: las líneas de **ENTRADA** aceptan un costo opcional
    (`ajuste_stock_detalle.ajstdcosto`); si se carga, pondera el CMP como una compra
    (`ProductoImpl.actualizarCostoPorCompra`) y valoriza el movimiento con ese costo — resuelve
    la **carga inicial** (CMP arranca > 0). Sin costo, o en SALIDA, se valoriza al CMP actual.
    Front: input "Costo" habilitado solo en entrada + columna en la grilla.
  - **Costo de venta (nuevo)**: al **emitir** una venta de mercadería (Factura/Boleta/Ticket)
    `DocumentoImpl` genera una `SALIDA` valorizada al CMP (origen `FV`), y al **anular** la
    revierte con el mismo costo. ⚠️ Cambio de comportamiento: **las ventas ahora descuentan
    stock** (antes no) → un producto con `ctrlstock=true` y sin stock, con `stocknegativo=false`,
    hará fallar la emisión. Usa el depósito por defecto (la venta no captura depósito).
    Diferido: Nota de crédito / débito (no mueven stock por ahora) y conversión de moneda.
- **Compras**: módulo de Compras a Proveedores (backend `Compra`/`CompraImpl` + front
  `listacompras`/`nuevacompra`, componente `ModalProveedor`), UI alineada a Facturación
  Venta. Renombrado de "Compras a Proveedores" → **"Compras"** (menú + pantallas). Estado de
  la grilla sin colores. *(Módulo aún sin commitear al iniciar esta etapa.)*
  - **Autocompletar proveedor por RUC (nuevo)**: en el RUC (Enter o blur) primero busca en el
    tenant (`ProveedorService.buscarPorRuc`, ignora el DV); si no existe, consulta el padrón de
    RUC del administrador (`SearchRuc` → FacturAdmin `:9097/fact/registro-txt/buscar`) y
    autocompleta la razón. Al **guardar**, si el proveedor no estaba en el tenant se **crea
    automáticamente** por RUC (`ProveedorImpl.resolverProveedorId`, patrón `resolverClienteId`
    de facturación), con defaults (jurídica/contribuyente/tipo_documento 9). Validación: en
    factura **no electrónica**, el vencimiento del timbrado no puede ser anterior a la fecha
    de la factura. Checkboxes usan `.checkbox-field` (convención en `apps/web/CLAUDE.md`).
- **Bancos**: módulo completo (cuentas, libro de movimientos, cheques propios/terceros,
  chequeras, conciliación con carga de extracto por Excel, órdenes de pago).
- **Unidad de medida**: `um_decimales` define cómo se formatea la cantidad del producto
  (0 = enteros, bloquea la coma).
