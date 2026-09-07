import { listProducto } from "../../js/apiEndpoints.js";
import { postData } from "../../js/apiService.js";

// Buscador de productos SIN depósito: lista todos los productos (producto/list),
// no depende de stock. Pensado para filtros/reportes donde solo se necesita la descripción.
function mapProducto(item) {
    return {
        id: item.proid,
        descripcion: item.prodesc || "",
        gtin: item.gtin || ""
    };
}

export class ModalBuscarProducto {
    constructor(config = {}) {
        this.pageSize = config.pageSize || 500;
        this.title = config.title || "Buscar Producto";
        this.onSelect = config.onSelect || null;
        this.modalId = config.modalId || "globalProductoBuscarSimpleModal";
        this.items = [];
        this.totalRecords = 0;
        this.offset = 0;
        this.loading = false;
        this.hasMore = true;
        this.searchTimer = null;
        this.minSearchChars = config.minSearchChars || 0;
        this.requestSequence = 0;
        this.activeIndex = -1;   // fila resaltada para navegación con flechas
        this.handleDocumentKeydown = this.handleDocumentKeydown.bind(this);
        this.asegurarDom();
        this.vincularEventos();
    }

    asegurarDom() {
        let modal = document.getElementById(this.modalId);
        if (!modal) {
            modal = document.createElement("div");
            modal.id = this.modalId;
            modal.className = "modal modal-producto-global";
            modal.innerHTML = `
                <div class="modal-content-vw modal-content-producto-global">
                    <div class="modal-header">
                        <h2 class="tituloform">${this.title}</h2>
                        <button type="button" class="modal-close" data-modal-buscarpro-close>×</button>
                    </div>
                    <div class="modal-body">
                        <div class="modal-producto-toolbar">
                            <label for="${this.modalId}_buscar">Buscar</label>
                            <input type="text" id="${this.modalId}_buscar" class="form-control input-estilizado" placeholder="Buscar por código o descripción..." autocomplete="off">
                        </div>
                        <div class="modal-producto-table" data-modal-buscarpro-scroll>
                            <table>
                                <thead>
                                    <tr class="sm">
                                        <th>ID</th>
                                        <th>Descripción</th>
                                        <th>GTIN</th>
                                    </tr>
                                </thead>
                                <tbody data-modal-buscarpro-body>
                                    <tr class="sm">
                                        <td colspan="3">
                                            <div class="empty-state">
                                                <i class="fa-solid fa-box-open"></i>
                                                <h3>Sin productos para mostrar</h3>
                                                <p>Realiza una búsqueda para listar productos.</p>
                                            </div>
                                        </td>
                                    </tr>
                                </tbody>
                            </table>
                        </div>
                        <div class="modal-producto-status" data-modal-buscarpro-status>
                            <span class="modal-producto-status-numero" data-modal-buscarpro-status-numero>0</span>
                            <span class="modal-producto-status-texto" data-modal-buscarpro-status-texto>productos</span>
                        </div>
                    </div>
                </div>
            `;
            document.body.appendChild(modal);
        }

        this.modal = modal;
        this.searchInput = modal.querySelector(`#${this.modalId}_buscar`);
        this.tableBody = modal.querySelector("[data-modal-buscarpro-body]");
        this.scrollContainer = modal.querySelector("[data-modal-buscarpro-scroll]");
        this.statusNumero = modal.querySelector("[data-modal-buscarpro-status-numero]");
        this.statusTexto = modal.querySelector("[data-modal-buscarpro-status-texto]");
        this.closeButton = modal.querySelector("[data-modal-buscarpro-close]");
    }

    vincularEventos() {
        this.closeButton.addEventListener("click", () => this.cerrar());
        this.modal.addEventListener("click", (event) => {
            if (event.target === this.modal) {
                this.cerrar();
            }
        });
        this.searchInput.addEventListener("input", () => {
            clearTimeout(this.searchTimer);
            this.searchTimer = setTimeout(() => {
                this.recargar();
            }, 220);
        });
        this.scrollContainer.addEventListener("scroll", () => {
            this.handleScroll();
        });
        document.addEventListener("keydown", this.handleDocumentKeydown);
    }

    handleDocumentKeydown(event) {
        if (!this.estaAbierto()) {
            return;
        }

        if (event.key === "Escape") {
            event.stopImmediatePropagation();
            this.cerrar();
            return;
        }

        if (event.key === "ArrowDown") {
            event.preventDefault();
            this.moverSeleccion(1);
            return;
        }

        if (event.key === "ArrowUp") {
            event.preventDefault();
            this.moverSeleccion(-1);
            return;
        }

        if (event.key === "Enter") {
            // Con una sola fila (o una fila resaltada por las flechas) el Enter la selecciona.
            if (this.activeIndex >= 0 && this.activeIndex < this.items.length) {
                event.preventDefault();
                event.stopImmediatePropagation();
                this.seleccionar(this.activeIndex);
            }
        }
    }

    moverSeleccion(delta) {
        if (!this.items.length) {
            return;
        }
        const siguiente = this.activeIndex < 0
            ? 0
            : Math.min(Math.max(this.activeIndex + delta, 0), this.items.length - 1);
        this.activeIndex = siguiente;
        this.aplicarResaltado();
    }

    aplicarResaltado() {
        const filas = this.tableBody.querySelectorAll(".modal-producto-row");
        filas.forEach((fila, index) => {
            const activa = index === this.activeIndex;
            fila.classList.toggle("is-active", activa);
            if (activa) {
                fila.scrollIntoView({ block: "nearest" });
            }
        });
    }

    seleccionar(index) {
        const item = this.items[index];
        if (!item) {
            return;
        }
        if (this.onSelect) {
            this.onSelect(item);
        }
        this.cerrar();
    }

    estaAbierto() {
        return this.modal.classList.contains("active");
    }

    async abrir(config = {}) {
        this.onSelect = config.onSelect || this.onSelect;
        const query = config.query ?? "";
        this.modal.classList.add("active");
        this.searchInput.value = query;
        await this.recargar();
        setTimeout(() => {
            this.searchInput.focus();
            this.searchInput.select();
        }, 80);
    }

    cerrar() {
        this.modal.classList.remove("active");
    }

    actualizarEstado(numero, texto = "productos") {
        this.statusNumero.textContent = String(numero ?? 0);
        this.statusTexto.textContent = texto;
    }

    async recargar() {
        const texto = this.searchInput.value.trim();
        if (texto.length > 0 && texto.length < this.minSearchChars) {
            return;
        }
        this.offset = 0;
        this.hasMore = true;
        await this.cargarMas(true);
    }

    async cargarMas(reset = false) {
        if (this.loading || !this.hasMore) {
            return;
        }

        const texto = this.searchInput.value.trim();
        const requestId = ++this.requestSequence;
        this.loading = true;
        this.scrollContainer.classList.add("is-loading");

        try {
            const filtro = {
                texto,
                limit: this.pageSize,
                offset: this.offset
            };

            const response = await postData(listProducto, filtro, "Producto");
            if (requestId !== this.requestSequence) {
                return;
            }

            const nuevos = (response.objectsList || []).map(mapProducto);
            const nextTotalRecords = Number(response.totalRecords || 0);
            const nextOffset = this.offset + nuevos.length;
            const nextHasMore = nuevos.length === this.pageSize && (nextTotalRecords === 0 || nextOffset < nextTotalRecords);
            const nextItems = reset ? nuevos : [...this.items, ...nuevos];

            this.totalRecords = nextTotalRecords;
            this.offset = nextOffset;
            this.hasMore = nextHasMore;
            this.items = nextItems;
            this.renderizarFilas();
            this.actualizarEstado(this.totalRecords || this.items.length, "productos");
        } catch (error) {
            console.error("Error cargando productos para el buscador:", error);
            if (!this.items.length) {
                this.tableBody.innerHTML = `
                    <tr class="sm">
                        <td colspan="3">
                            <div class="empty-state">
                                <i class="fa-solid fa-triangle-exclamation"></i>
                                <h3>No se pudo cargar la lista</h3>
                                <p>Verifica la conexión con el backend.</p>
                            </div>
                        </td>
                    </tr>
                `;
            }
            this.actualizarEstado(0, "error al cargar");
        } finally {
            this.loading = false;
            this.scrollContainer.classList.remove("is-loading");
        }
    }

    handleScroll() {
        if (this.loading || !this.hasMore) {
            return;
        }
        const threshold = 180;
        const remaining = this.scrollContainer.scrollHeight - this.scrollContainer.scrollTop - this.scrollContainer.clientHeight;
        if (remaining <= threshold) {
            this.cargarMas();
        }
    }

    renderizarFilas() {
        if (!this.items.length) {
            this.activeIndex = -1;
            this.tableBody.innerHTML = `
                <tr class="sm">
                    <td colspan="3">
                        <div class="empty-state">
                            <i class="fa-solid fa-box-open"></i>
                            <h3>Sin productos para mostrar</h3>
                            <p>No se encontraron coincidencias.</p>
                        </div>
                    </td>
                </tr>
            `;
            return;
        }

        this.tableBody.innerHTML = this.items.map((item) => `
            <tr class="sm modal-producto-row" data-producto-id="${item.id ?? ""}">
                <td data-label="ID">${item.id ?? ""}</td>
                <td data-label="Descripción">${item.descripcion || ""}</td>
                <td data-label="GTIN">${item.gtin || ""}</td>
            </tr>
        `).join("");

        // Con una sola coincidencia se resalta para que el Enter la seleccione directo;
        // con varias, la selección empieza recién al usar las flechas.
        this.activeIndex = this.items.length === 1 ? 0 : -1;
        this.aplicarResaltado();

        this.tableBody.querySelectorAll(".modal-producto-row").forEach((row, index) => {
            row.addEventListener("click", () => this.seleccionar(index));
        });
    }
}

export default ModalBuscarProducto;
