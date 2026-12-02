package fr.stockshop.stock_api.quantity.mapper;

import fr.stockshop.stock_api.common.i18n.LibelleTraduit;
import fr.stockshop.stock_api.quantity.dto.QuantityTypeResponse;
import fr.stockshop.stock_api.quantity.dto.QuantityUnitResponse;
import fr.stockshop.stock_api.quantity.entity.QuantityType;
import fr.stockshop.stock_api.quantity.entity.QuantityUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Les libellés sont traduits dans la langue de la requête à partir du code (ex. "weight", "kg").
 */
@Component
@RequiredArgsConstructor
public class QuantityReferenceMapper {

  private final LibelleTraduit libelleTraduit;

  public QuantityTypeResponse toTypeResponse(QuantityType quantityType) {
    return new QuantityTypeResponse(
        quantityType.getId(),
        quantityType.getCode(),
        libelleTraduit.traduire(
            "quantity.type." + quantityType.getCode(), quantityType.getLabel()));
  }

  public QuantityUnitResponse toUnitResponse(QuantityUnit quantityUnit) {
    return new QuantityUnitResponse(
        quantityUnit.getId(),
        quantityUnit.getCode(),
        libelleTraduit.traduire("quantity.unit." + quantityUnit.getCode(), quantityUnit.getLabel()),
        quantityUnit.getConversionFactor(),
        quantityUnit.isBaseUnit());
  }
}
