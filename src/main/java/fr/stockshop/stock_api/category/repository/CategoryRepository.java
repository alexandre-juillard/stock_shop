package fr.stockshop.stock_api.category.repository;

import fr.stockshop.stock_api.category.entity.Category;
import fr.stockshop.stock_api.user.entity.User;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, UUID> {

  List<Category> findByUserOrderByDefaultCategoryDescNameAsc(User user);

  Optional<Category> findByIdAndUser(UUID id, User user);

  boolean existsByUserAndNameIgnoreCase(User user, String name);

  boolean existsByUserAndNameIgnoreCaseAndIdNot(User user, String name, UUID excludedId);

  Optional<Category> findByUserAndDefaultCategoryTrue(User user);

  /** Rattache tous les produits d'une catégorie à une autre (avant suppression de la source). */
  @Modifying(flushAutomatically = true)
  @Query("UPDATE Product p SET p.category = :categorieCible WHERE p.category = :categorieSource")
  int deplacerProduits(
      @Param("categorieSource") Category categorieSource,
      @Param("categorieCible") Category categorieCible);
}
