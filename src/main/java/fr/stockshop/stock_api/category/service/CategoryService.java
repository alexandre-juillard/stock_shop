package fr.stockshop.stock_api.category.service;

import fr.stockshop.stock_api.category.dto.CategoryResponse;
import fr.stockshop.stock_api.category.dto.CreateCategoryRequest;
import fr.stockshop.stock_api.category.dto.UpdateCategoryRequest;
import fr.stockshop.stock_api.category.entity.Category;
import fr.stockshop.stock_api.category.mapper.CategoryMapper;
import fr.stockshop.stock_api.category.repository.CategoryRepository;
import fr.stockshop.stock_api.exception.CategoryDefaultNotDeletableException;
import fr.stockshop.stock_api.exception.CategoryNameAlreadyExistsException;
import fr.stockshop.stock_api.exception.CategoryNotFoundException;
import fr.stockshop.stock_api.user.entity.User;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CategoryService {

  private static final String COULEUR_CATEGORIE_PAR_DEFAUT = "#9E9E9E";

  private final CategoryRepository categoryRepository;
  private final CategoryMapper categoryMapper;
  private final MessageSource messageSource;

  @Transactional(readOnly = true)
  public List<CategoryResponse> listCategories(User currentUser) {
    return categoryRepository.findByUserOrderByDefaultCategoryDescNameAsc(currentUser).stream()
        .map(categoryMapper::toResponse)
        .toList();
  }

  @Transactional
  public CategoryResponse createCategory(User currentUser, CreateCategoryRequest request) {
    String nomNormalise = request.name().trim();

    if (categoryRepository.existsByUserAndNameIgnoreCase(currentUser, nomNormalise)) {
      throw new CategoryNameAlreadyExistsException(nomNormalise);
    }

    Category category =
        Category.builder().user(currentUser).name(nomNormalise).color(request.color()).build();

    try {
      return categoryMapper.toResponse(categoryRepository.save(category));
    } catch (DataIntegrityViolationException ex) {
      throw new CategoryNameAlreadyExistsException(nomNormalise);
    }
  }

  @Transactional
  public CategoryResponse updateCategory(
      User currentUser, UUID categoryId, UpdateCategoryRequest request) {
    Category category = resolveOwnedCategory(currentUser, categoryId);
    String nomNormalise = request.name().trim();

    if (categoryRepository.existsByUserAndNameIgnoreCaseAndIdNot(
        currentUser, nomNormalise, categoryId)) {
      throw new CategoryNameAlreadyExistsException(nomNormalise);
    }

    category.setName(nomNormalise);
    category.setColor(request.color());

    try {
      return categoryMapper.toResponse(categoryRepository.save(category));
    } catch (DataIntegrityViolationException ex) {
      throw new CategoryNameAlreadyExistsException(nomNormalise);
    }
  }

  /**
   * Supprime une catégorie : ses produits (et donc leur stock, liste de courses et recettes) sont
   * conservés et rattachés à la catégorie par défaut, qui elle ne peut pas être supprimée.
   */
  @Transactional
  public void deleteCategory(User currentUser, UUID categoryId) {
    Category category = resolveOwnedCategory(currentUser, categoryId);
    if (category.isDefaultCategory()) {
      throw new CategoryDefaultNotDeletableException(categoryId);
    }

    categoryRepository.deplacerProduits(category, obtenirCategorieParDefaut(currentUser));
    categoryRepository.delete(category);
  }

  /** Retourne la catégorie "Sans catégorie" de l'utilisateur, en la créant si besoin. */
  @Transactional
  public Category obtenirCategorieParDefaut(User utilisateur) {
    return categoryRepository
        .findByUserAndDefaultCategoryTrue(utilisateur)
        .orElseGet(
            () ->
                categoryRepository.save(
                    Category.builder()
                        .user(utilisateur)
                        .name(nomCategorieParDefaut(utilisateur))
                        .color(COULEUR_CATEGORIE_PAR_DEFAUT)
                        .defaultCategory(true)
                        .build()));
  }

  private String nomCategorieParDefaut(User utilisateur) {
    String langue = utilisateur.getPreferredLocale();
    Locale locale =
        langue == null || langue.isBlank() ? Locale.FRENCH : Locale.forLanguageTag(langue);
    return messageSource.getMessage("category.default.name", null, locale);
  }

  private Category resolveOwnedCategory(User currentUser, UUID categoryId) {
    Category category =
        categoryRepository
            .findById(categoryId)
            .orElseThrow(() -> new CategoryNotFoundException(categoryId));

    if (!category.getUser().getId().equals(currentUser.getId())) {
      throw new AccessDeniedException("Category does not belong to current user");
    }

    return category;
  }
}
