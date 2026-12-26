package dev.joseluisgs.tiendaapidaw.rest.productos.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.groups.Default;
import com.fasterxml.jackson.annotation.JsonAutoDetect;
import lombok.Builder;
import lombok.Data;
import org.hibernate.validator.constraints.Length;

@Data
@Builder
// Jackson 3 ya no usa el constructor de paquete que genera @Builder: hacemos visible cualquier
// constructor (creador implícito) para poder deserializar la petición sin cambiar el estilo del DTO
@JsonAutoDetect(creatorVisibility = JsonAutoDetect.Visibility.ANY)
@Schema(description = "Producto a actualizar")
public class ProductoUpdateRequest {
    // @Length y @NotBlank pertenecen solo al grupo Default: se aplican en POST/PUT pero NO en
    // PATCH (grupo PartialUpdate), donde el cliente puede omitir campos. Ver PartialUpdate.java.
    @Length(min = 3, message = "El nombre debe tener al menos 3 caracteres")
    @Schema(description = "Marca del producto", example = "Babolat")
    private final String marca;

    @Schema(description = "Modelo del producto", example = "Aero 98")
    @NotBlank(message = "El modelo no puede estar vacío")
    private final String modelo;

    @Length(min = 3, message = "La descripción debe tener al menos 3 caracteres")
    @Schema(description = "Descripción del producto", example = "Raqueta de tenis")
    private final String descripcion;

    // @Min se valida TAMBIÉN en PATCH: si el precio llega, no puede ser negativo
    @Min(value = 0, message = "El precio no puede ser negativo", groups = {Default.class, PartialUpdate.class})
    @Schema(description = "Precio del producto", example = "100.0")
    private final Double precio;

    @Schema(description = "Imagen del producto", example = "https://via.placeholder.com/150")
    private final String imagen;

    @Schema(description = "Categoría del producto", example = "DEPORTES")
    private final String categoria;

    @Min(value = 0, message = "El stock no puede ser negativo", groups = {Default.class, PartialUpdate.class})
    @Schema(description = "Stock del producto", example = "10")
    private final Integer stock;

    @Schema(description = "Si el producto está eliminado", example = "false")
    private final Boolean isDeleted;
}

