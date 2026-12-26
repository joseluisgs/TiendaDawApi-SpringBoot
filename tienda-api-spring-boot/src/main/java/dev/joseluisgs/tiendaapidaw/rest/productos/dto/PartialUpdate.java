package dev.joseluisgs.tiendaapidaw.rest.productos.dto;

/**
 * Grupo de validación para actualizaciones PARCIAles (PATCH).
 *
 * <p>Las restricciones de PRESENCIA ({@code @NotBlank}, {@code @Length}) pertenecen solo al
 * grupo {@link jakarta.validation.groups.Default} y, por tanto, NO se ejecutan en un PATCH:
 * el cliente puede omitir los campos que no quiere tocar. Las restricciones numéricas
 * ({@code @Min}) se declaran en {@code {Default, PartialUpdate}} para seguir aplicándose
 * cuando el campo SÍ se envía.</p>
 */
public interface PartialUpdate {
}
