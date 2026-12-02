package fr.stockshop.stock_api.quantity.service;

import fr.stockshop.stock_api.exception.QuantityTypeNotFoundException;
import fr.stockshop.stock_api.quantity.dto.QuantityTypeResponse;
import fr.stockshop.stock_api.quantity.dto.QuantityUnitResponse;
import fr.stockshop.stock_api.quantity.entity.QuantityType;
import fr.stockshop.stock_api.quantity.mapper.QuantityReferenceMapper;
import fr.stockshop.stock_api.quantity.repository.QuantityTypeRepository;
import fr.stockshop.stock_api.quantity.repository.QuantityUnitRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class QuantityReferenceService {

  private final QuantityTypeRepository quantityTypeRepository;
  private final QuantityUnitRepository quantityUnitRepository;
  private final QuantityReferenceMapper quantityReferenceMapper;

  @Transactional(readOnly = true)
  @Cacheable(
      value = "quantityTypes",
      key = "T(org.springframework.context.i18n.LocaleContextHolder).getLocale().getLanguage()")
  public List<QuantityTypeResponse> listQuantityTypes() {
    return quantityTypeRepository.findAllByOrderByCodeAsc().stream()
        .map(quantityReferenceMapper::toTypeResponse)
        .toList();
  }

  /** Accepte l'identifiant du type (UUID, utilisé par l'app mobile) ou son code (ex. "weight"). */
  @Transactional(readOnly = true)
  @Cacheable(
      value = "quantityUnitsByType",
      key =
          "#identifiantOuCode + '-' + T(org.springframework.context.i18n.LocaleContextHolder).getLocale().getLanguage()")
  public List<QuantityUnitResponse> listUnitsByType(String identifiantOuCode) {
    QuantityType quantityType =
        rechercherTypeParIdentifiant(identifiantOuCode)
            .or(() -> quantityTypeRepository.findByCode(identifiantOuCode))
            .orElseThrow(() -> new QuantityTypeNotFoundException(identifiantOuCode));

    return quantityUnitRepository.findByQuantityTypeOrderBySortOrderAsc(quantityType).stream()
        .map(quantityReferenceMapper::toUnitResponse)
        .toList();
  }

  private Optional<QuantityType> rechercherTypeParIdentifiant(String identifiantOuCode) {
    try {
      return quantityTypeRepository.findById(UUID.fromString(identifiantOuCode));
    } catch (IllegalArgumentException formatNonUuid) {
      return Optional.empty();
    }
  }
}
