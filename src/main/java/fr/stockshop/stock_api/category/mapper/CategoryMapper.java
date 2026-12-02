package fr.stockshop.stock_api.category.mapper;

import fr.stockshop.stock_api.category.dto.CategoryResponse;
import fr.stockshop.stock_api.category.entity.Category;
import fr.stockshop.stock_api.common.i18n.LibelleTraduit;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CategoryMapper {

  /**
   * Noms d'origine de la catégorie par défaut : tant qu'ils ne sont pas renommés, on les traduit.
   */
  private static final Set<String> NOMS_PAR_DEFAUT = Set.of("Sans catégorie", "Uncategorized");

  private final LibelleTraduit libelleTraduit;

  public CategoryResponse toResponse(Category category) {
    return new CategoryResponse(
        category.getId(), nomAffiche(category), category.getColor(), category.isDefaultCategory());
  }

  public String nomAffiche(Category category) {
    if (category.isDefaultCategory() && NOMS_PAR_DEFAUT.contains(category.getName())) {
      return libelleTraduit.traduire("category.default.name", category.getName());
    }
    return category.getName();
  }
}
