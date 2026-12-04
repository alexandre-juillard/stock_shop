package fr.stockshop.stock_api.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.stockshop.stock_api.TestcontainersConfiguration;
import fr.stockshop.stock_api.category.entity.Category;
import fr.stockshop.stock_api.category.repository.CategoryRepository;
import fr.stockshop.stock_api.mail.EmailService;
import fr.stockshop.stock_api.user.entity.User;
import fr.stockshop.stock_api.user.repository.UserRepository;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
class RecipeIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private UserRepository userRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private JdbcTemplate jdbcTemplate;
  @MockitoBean private EmailService emailService;

  private final ObjectMapper objectMapper = new ObjectMapper();

  @Test
  void createRecipeReturnsCreatedPayloadWhenIngredientsReferenceExistingStock() throws Exception {
    String email = "recipes-create-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#112233");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Basilic", weightTypeId, kgUnitId, productId, true);
    insertStockItem(user.getId(), productId, 2.0);

    String responseBody =
        mockMvc
            .perform(
                post("/api/recipes")
                    .header("Authorization", "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        objectMapper.writeValueAsString(
                            Map.of(
                                "name",
                                "Pesto",
                                "ingredients",
                                List.of(
                                    Map.of(
                                        "productId",
                                        productId,
                                        "quantity",
                                        0.250,
                                        "unitId",
                                        kgUnitId))))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isNotEmpty())
            .andExpect(jsonPath("$.name").value("Pesto"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    UUID recipeId = UUID.fromString(objectMapper.readTree(responseBody).get("id").asText());

    Integer recipeCount =
        jdbcTemplate.queryForObject(
            "select count(*) from recipes where id = ? and user_id = ? and name = ?",
            Integer.class,
            recipeId,
            user.getId(),
            "Pesto");
    Integer ingredientCount =
        jdbcTemplate.queryForObject(
            "select count(*) from recipe_ingredients where recipe_id = ? and product_id = ? and unit_id = ?",
            Integer.class,
            recipeId,
            productId,
            kgUnitId);

    assertThat(recipeCount).isEqualTo(1);
    assertThat(ingredientCount).isEqualTo(1);
  }

  @Test
  void createRecipeWithBlankNameReturnsBadRequest() throws Exception {
    String token = registerActivateAndLogin("recipes-blank-" + UUID.randomUUID() + "@test.fr");

    mockMvc
        .perform(
            post("/api/recipes")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "   "))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.name").isNotEmpty());
  }

  @Test
  void createRecipeWithNameLongerThan200ReturnsBadRequest() throws Exception {
    String token = registerActivateAndLogin("recipes-max-" + UUID.randomUUID() + "@test.fr");

    mockMvc
        .perform(
            post("/api/recipes")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "a".repeat(201)))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors.name").isNotEmpty());
  }

  @Test
  void createRecipeWithProductOutOfStockReturnsBadRequest() throws Exception {
    String email = "recipes-outstock-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#445566");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Noisette", weightTypeId, kgUnitId, productId, true);

    mockMvc
        .perform(
            post("/api/recipes")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of(
                            "name",
                            "Pate",
                            "ingredients",
                            List.of(
                                Map.of(
                                    "productId",
                                    productId,
                                    "quantity",
                                    1.0,
                                    "unitId",
                                    kgUnitId))))))
        .andExpect(status().isBadRequest());
  }

  @Test
  void createRecipeWithIncompatibleUnitReturnsBadRequest() throws Exception {
    String email = "recipes-unit-mm-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#667788");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID literUnitId = literUnitId();
    UUID productId = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Farine", weightTypeId, kgUnitId, productId, true);
    insertStockItem(user.getId(), productId, 4.0);

    mockMvc
        .perform(
            post("/api/recipes")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of(
                            "name",
                            "Crepes",
                            "ingredients",
                            List.of(
                                Map.of(
                                    "productId",
                                    productId,
                                    "quantity",
                                    1.0,
                                    "unitId",
                                    literUnitId))))))
        .andExpect(status().isBadRequest());
  }

  @Test
  void listRecipesReturnsOnlyCurrentUserWithIngredientCountAndCreatedAt() throws Exception {
    String email = "recipes-list-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#778899");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId1 = UUID.randomUUID();
    UUID productId2 = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Tomate", weightTypeId, kgUnitId, productId1, true);
    insertProduct(user.getId(), categoryId, "Mozzarella", weightTypeId, kgUnitId, productId2, true);

    UUID oldRecipeId =
        insertRecipe(user.getId(), "Salade caprese", Instant.parse("2026-08-20T10:00:00Z"));
    insertRecipeIngredient(oldRecipeId, productId1, kgUnitId, 0.300);
    insertRecipeIngredient(oldRecipeId, productId2, kgUnitId, 0.200);

    UUID recentRecipeId =
        insertRecipe(user.getId(), "Soupe tomate", Instant.parse("2026-08-21T10:00:00Z"));
    insertRecipeIngredient(recentRecipeId, productId1, kgUnitId, 0.800);

    String otherEmail = "recipes-list-other-" + UUID.randomUUID() + "@test.fr";
    registerActivateAndLogin(otherEmail);
    User otherUser = userRepository.findByEmail(otherEmail).orElseThrow();
    insertRecipe(otherUser.getId(), "Recette privee", Instant.parse("2026-08-22T10:00:00Z"));

    mockMvc
        .perform(get("/api/recipes").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].id").value(recentRecipeId.toString()))
        .andExpect(jsonPath("$[0].name").value("Soupe tomate"))
        .andExpect(jsonPath("$[0].ingredientCount").value(1))
        .andExpect(jsonPath("$[0].createdAt").isNotEmpty())
        .andExpect(jsonPath("$[1].id").value(oldRecipeId.toString()))
        .andExpect(jsonPath("$[1].ingredientCount").value(2));
  }

  @Test
  void getRecipeByIdReturnsFullIngredients() throws Exception {
    String email = "recipes-detail-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#8899AA");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(
        user.getId(), categoryId, "Pomme de terre", weightTypeId, kgUnitId, productId, true);

    UUID recipeId = insertRecipe(user.getId(), "Puree", Instant.parse("2026-08-21T12:00:00Z"));
    insertRecipeIngredient(recipeId, productId, kgUnitId, 1.500);

    mockMvc
        .perform(get("/api/recipes/" + recipeId).header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(recipeId.toString()))
        .andExpect(jsonPath("$.name").value("Puree"))
        .andExpect(jsonPath("$.ingredients.length()").value(1))
        .andExpect(jsonPath("$.ingredients[0].product.id").value(productId.toString()))
        .andExpect(jsonPath("$.ingredients[0].product.name").value("Pomme de terre"))
        .andExpect(jsonPath("$.ingredients[0].quantity").value(1.5))
        .andExpect(jsonPath("$.ingredients[0].unit.id").value(kgUnitId.toString()))
        .andExpect(jsonPath("$.ingredients[0].unit.code").value("kg"))
        .andExpect(jsonPath("$.ingredients[0].unit.label").value("Kilogramme"));
  }

  @Test
  void getRecipeOwnedByAnotherUserReturnsForbidden() throws Exception {
    String ownerEmail = "recipes-owner-" + UUID.randomUUID() + "@test.fr";
    registerActivateAndLogin(ownerEmail);
    User owner = userRepository.findByEmail(ownerEmail).orElseThrow();

    UUID recipeId = insertRecipe(owner.getId(), "Secrete", Instant.parse("2026-08-21T12:00:00Z"));

    String outsiderToken =
        registerActivateAndLogin("recipes-outsider-" + UUID.randomUUID() + "@test.fr");

    mockMvc
        .perform(get("/api/recipes/" + recipeId).header("Authorization", "Bearer " + outsiderToken))
        .andExpect(status().isForbidden());
  }

  @Test
  void updateRecipeReturnsUpdatedPayloadWhenNameIsValid() throws Exception {
    String email = "recipes-update-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID recipeId = insertRecipe(user.getId(), "Ancien nom", Instant.parse("2026-08-21T14:00:00Z"));

    mockMvc
        .perform(
            put("/api/recipes/" + recipeId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "Nouveau nom"))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(recipeId.toString()))
        .andExpect(jsonPath("$.name").value("Nouveau nom"));

    String recipeName =
        jdbcTemplate.queryForObject(
            "select name from recipes where id = ?", String.class, recipeId);
    assertThat(recipeName).isEqualTo("Nouveau nom");
  }

  @Test
  void deleteRecipeRemovesRecipeAndIngredientsReturnsNoContent() throws Exception {
    String email = "recipes-delete-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#99AABB");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Courgette", weightTypeId, kgUnitId, productId, true);
    insertStockItem(user.getId(), productId, 2.0);

    UUID recipeId =
        insertRecipe(user.getId(), "A supprimer", Instant.parse("2026-08-21T15:00:00Z"));
    insertRecipeIngredient(recipeId, productId, kgUnitId, 0.500);

    mockMvc
        .perform(delete("/api/recipes/" + recipeId).header("Authorization", "Bearer " + token))
        .andExpect(status().isNoContent());

    Integer recipeCount =
        jdbcTemplate.queryForObject(
            "select count(*) from recipes where id = ?", Integer.class, recipeId);
    Integer ingredientCount =
        jdbcTemplate.queryForObject(
            "select count(*) from recipe_ingredients where recipe_id = ?", Integer.class, recipeId);

    assertThat(recipeCount).isEqualTo(0);
    assertThat(ingredientCount).isEqualTo(0);
  }

  @Test
  void updateRecipeOwnedByAnotherUserReturnsForbidden() throws Exception {
    String ownerEmail = "recipes-owner-update-" + UUID.randomUUID() + "@test.fr";
    registerActivateAndLogin(ownerEmail);
    User owner = userRepository.findByEmail(ownerEmail).orElseThrow();

    UUID recipeId =
        insertRecipe(owner.getId(), "Recette privee", Instant.parse("2026-08-21T16:00:00Z"));

    String outsiderToken =
        registerActivateAndLogin("recipes-outsider-update-" + UUID.randomUUID() + "@test.fr");

    mockMvc
        .perform(
            put("/api/recipes/" + recipeId)
                .header("Authorization", "Bearer " + outsiderToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "Nouveau nom"))))
        .andExpect(status().isForbidden());
  }

  @Test
  void deleteRecipeOwnedByAnotherUserReturnsForbidden() throws Exception {
    String ownerEmail = "recipes-owner-delete-" + UUID.randomUUID() + "@test.fr";
    registerActivateAndLogin(ownerEmail);
    User owner = userRepository.findByEmail(ownerEmail).orElseThrow();

    UUID recipeId =
        insertRecipe(owner.getId(), "Recette privee", Instant.parse("2026-08-21T17:00:00Z"));

    String outsiderToken =
        registerActivateAndLogin("recipes-outsider-delete-" + UUID.randomUUID() + "@test.fr");

    mockMvc
        .perform(
            delete("/api/recipes/" + recipeId).header("Authorization", "Bearer " + outsiderToken))
        .andExpect(status().isForbidden());
  }

  @Test
  void addIngredientCreatesRecipeIngredientReturnsCreated() throws Exception {
    String email = "recipes-add-ingredient-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#ABCDEF");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Riz", weightTypeId, kgUnitId, productId, true);
    insertStockItem(user.getId(), productId, 5.0);

    UUID recipeId = insertRecipe(user.getId(), "Risotto", Instant.parse("2026-08-21T18:00:00Z"));

    mockMvc
        .perform(
            post("/api/recipes/" + recipeId + "/ingredients")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("productId", productId, "quantity", 0.350, "unitId", kgUnitId))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.product.id").value(productId.toString()))
        .andExpect(jsonPath("$.product.name").value("Riz"))
        .andExpect(jsonPath("$.quantity").value(0.35))
        .andExpect(jsonPath("$.unit.id").value(kgUnitId.toString()))
        .andExpect(jsonPath("$.unit.code").value("kg"));

    Integer ingredientCount =
        jdbcTemplate.queryForObject(
            "select count(*) from recipe_ingredients where recipe_id = ? and product_id = ? and unit_id = ?",
            Integer.class,
            recipeId,
            productId,
            kgUnitId);
    assertThat(ingredientCount).isEqualTo(1);
  }

  @Test
  void addIngredientWithIncompatibleUnitReturnsBadRequest() throws Exception {
    String email = "recipes-add-mm-unit-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#A1B2C3");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID literUnitId = literUnitId();
    UUID productId = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Farine", weightTypeId, kgUnitId, productId, true);
    insertStockItem(user.getId(), productId, 2.0);

    UUID recipeId = insertRecipe(user.getId(), "Crepes", Instant.parse("2026-08-21T18:10:00Z"));

    mockMvc
        .perform(
            post("/api/recipes/" + recipeId + "/ingredients")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("productId", productId, "quantity", 1.0, "unitId", literUnitId))))
        .andExpect(status().isBadRequest());
  }

  @Test
  void addIngredientAlreadyPresentReturnsConflict() throws Exception {
    String email = "recipes-add-duplicate-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#C1D2E3");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Parmesan", weightTypeId, kgUnitId, productId, true);
    insertStockItem(user.getId(), productId, 1.0);

    UUID recipeId = insertRecipe(user.getId(), "Pates", Instant.parse("2026-08-21T18:20:00Z"));
    insertRecipeIngredient(recipeId, productId, kgUnitId, 0.100);

    mockMvc
        .perform(
            post("/api/recipes/" + recipeId + "/ingredients")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("productId", productId, "quantity", 0.200, "unitId", kgUnitId))))
        .andExpect(status().isConflict());
  }

  @Test
  void updateIngredientUpdatesQuantityAndUnitReturnsOk() throws Exception {
    String email = "recipes-update-ingredient-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#1122AA");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID gramUnitId = gramUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Tomate", weightTypeId, kgUnitId, productId, true);
    insertStockItem(user.getId(), productId, 3.0);

    UUID recipeId = insertRecipe(user.getId(), "Sauce", Instant.parse("2026-08-21T18:30:00Z"));
    insertRecipeIngredient(recipeId, productId, kgUnitId, 0.250);

    mockMvc
        .perform(
            put("/api/recipes/" + recipeId + "/ingredients/" + productId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("quantity", 500.0, "unitId", gramUnitId))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.product.id").value(productId.toString()))
        .andExpect(jsonPath("$.quantity").value(500.0))
        .andExpect(jsonPath("$.unit.id").value(gramUnitId.toString()))
        .andExpect(jsonPath("$.unit.code").value("g"));

    Map<String, Object> row =
        jdbcTemplate.queryForMap(
            "select quantity, unit_id from recipe_ingredients where recipe_id = ? and product_id = ?",
            recipeId,
            productId);
    assertThat(row.get("unit_id").toString()).isEqualTo(gramUnitId.toString());
    assertThat(row.get("quantity").toString()).isEqualTo("500.000");
  }

  @Test
  void deleteIngredientRemovesIngredientKeepsRecipeReturnsNoContent() throws Exception {
    String email = "recipes-delete-ingredient-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#2211AA");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Oignon", weightTypeId, kgUnitId, productId, true);
    insertStockItem(user.getId(), productId, 3.0);

    UUID recipeId = insertRecipe(user.getId(), "Soupe", Instant.parse("2026-08-21T18:40:00Z"));
    insertRecipeIngredient(recipeId, productId, kgUnitId, 0.120);

    mockMvc
        .perform(
            delete("/api/recipes/" + recipeId + "/ingredients/" + productId)
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isNoContent());

    Integer recipeCount =
        jdbcTemplate.queryForObject(
            "select count(*) from recipes where id = ?", Integer.class, recipeId);
    Integer ingredientCount =
        jdbcTemplate.queryForObject(
            "select count(*) from recipe_ingredients where recipe_id = ? and product_id = ?",
            Integer.class,
            recipeId,
            productId);

    assertThat(recipeCount).isEqualTo(1);
    assertThat(ingredientCount).isEqualTo(0);
  }

  @Test
  void updateIngredientOwnedByAnotherUserReturnsForbidden() throws Exception {
    String ownerEmail = "recipes-own-upd-ing-" + UUID.randomUUID() + "@test.fr";
    registerActivateAndLogin(ownerEmail);
    User owner = userRepository.findByEmail(ownerEmail).orElseThrow();

    UUID categoryId = saveCategory(owner, "Recettes", "#998877");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(owner.getId(), categoryId, "Ail", weightTypeId, kgUnitId, productId, true);
    insertStockItem(owner.getId(), productId, 1.0);

    UUID recipeId =
        insertRecipe(owner.getId(), "Recette privee", Instant.parse("2026-08-21T18:50:00Z"));
    insertRecipeIngredient(recipeId, productId, kgUnitId, 0.050);

    String outsiderToken =
        registerActivateAndLogin("recipes-out-upd-ing-" + UUID.randomUUID() + "@test.fr");

    mockMvc
        .perform(
            put("/api/recipes/" + recipeId + "/ingredients/" + productId)
                .header("Authorization", "Bearer " + outsiderToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(Map.of("quantity", 0.200, "unitId", kgUnitId))))
        .andExpect(status().isForbidden());
  }

  @Test
  void deleteIngredientOwnedByAnotherUserReturnsForbidden() throws Exception {
    String ownerEmail = "recipes-own-del-ing-" + UUID.randomUUID() + "@test.fr";
    registerActivateAndLogin(ownerEmail);
    User owner = userRepository.findByEmail(ownerEmail).orElseThrow();

    UUID categoryId = saveCategory(owner, "Recettes", "#887766");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID productId = UUID.randomUUID();
    insertProduct(owner.getId(), categoryId, "Sel", weightTypeId, kgUnitId, productId, true);
    insertStockItem(owner.getId(), productId, 1.0);

    UUID recipeId =
        insertRecipe(owner.getId(), "Recette privee", Instant.parse("2026-08-21T19:00:00Z"));
    insertRecipeIngredient(recipeId, productId, kgUnitId, 0.010);

    String outsiderToken =
        registerActivateAndLogin("recipes-out-del-ing-" + UUID.randomUUID() + "@test.fr");

    mockMvc
        .perform(
            delete("/api/recipes/" + recipeId + "/ingredients/" + productId)
                .header("Authorization", "Bearer " + outsiderToken))
        .andExpect(status().isForbidden());
  }

  @Test
  void consumeRecipeDeductsAllIngredientsWithUnitConversionReturnsOk() throws Exception {
    String email = "recipes-consume-ok-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#556677");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);
    UUID gramUnitId = gramUnitId(weightTypeId);

    UUID productId1 = UUID.randomUUID();
    UUID productId2 = UUID.randomUUID();
    insertProduct(user.getId(), categoryId, "Farine", weightTypeId, kgUnitId, productId1, true);
    insertProduct(user.getId(), categoryId, "Sucre", weightTypeId, kgUnitId, productId2, true);
    insertStockItem(user.getId(), productId1, 2.0);
    insertStockItem(user.getId(), productId2, 1.0);

    UUID recipeId = insertRecipe(user.getId(), "Gateau", Instant.parse("2026-08-22T10:00:00Z"));
    insertRecipeIngredient(recipeId, productId1, gramUnitId, 500.0);
    insertRecipeIngredient(recipeId, productId2, kgUnitId, 0.250);

    mockMvc
        .perform(
            post("/api/recipes/" + recipeId + "/consume")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.results.length()").value(2))
        .andExpect(jsonPath("$.results[0].productId").value(productId1.toString()))
        .andExpect(jsonPath("$.results[0].deducted").value(0.5))
        .andExpect(jsonPath("$.results[0].newStockQuantity").value(1.5))
        .andExpect(jsonPath("$.results[0].forced").value(false))
        .andExpect(jsonPath("$.results[1].productId").value(productId2.toString()))
        .andExpect(jsonPath("$.results[1].deducted").value(0.25))
        .andExpect(jsonPath("$.results[1].newStockQuantity").value(0.75))
        .andExpect(jsonPath("$.results[1].forced").value(false));

    BigDecimal remainingProduct1 =
        jdbcTemplate.queryForObject(
            "select quantity from stock_items where user_id = ? and product_id = ?",
            BigDecimal.class,
            user.getId(),
            productId1);
    BigDecimal remainingProduct2 =
        jdbcTemplate.queryForObject(
            "select quantity from stock_items where user_id = ? and product_id = ?",
            BigDecimal.class,
            user.getId(),
            productId2);

    assertThat(remainingProduct1).isEqualByComparingTo("1.500");
    assertThat(remainingProduct2).isEqualByComparingTo("0.750");
  }

  @Test
  void consumeRecipeWithoutForceReturnsConflictWhenMissingAndKeepsAtomicity() throws Exception {
    String email = "recipes-consume-missing-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#667788");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);

    UUID inStockProductId = UUID.randomUUID();
    UUID missingProductId = UUID.randomUUID();
    insertProduct(
        user.getId(), categoryId, "Tomate", weightTypeId, kgUnitId, inStockProductId, true);
    insertProduct(
        user.getId(), categoryId, "Poivron", weightTypeId, kgUnitId, missingProductId, true);
    insertStockItem(user.getId(), inStockProductId, 2.0);

    UUID recipeId =
        insertRecipe(user.getId(), "Ratatouille", Instant.parse("2026-08-22T11:00:00Z"));
    insertRecipeIngredient(recipeId, inStockProductId, kgUnitId, 0.500);
    insertRecipeIngredient(recipeId, missingProductId, kgUnitId, 0.200);

    mockMvc
        .perform(
            post("/api/recipes/" + recipeId + "/consume")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.missing.length()").value(1))
        .andExpect(jsonPath("$.missing[0].productId").value(missingProductId.toString()))
        .andExpect(jsonPath("$.insufficient.length()").value(0));

    BigDecimal remaining =
        jdbcTemplate.queryForObject(
            "select quantity from stock_items where user_id = ? and product_id = ?",
            BigDecimal.class,
            user.getId(),
            inStockProductId);
    assertThat(remaining).isEqualByComparingTo("2.000");
  }

  @Test
  void consumeRecipeWithoutForceReturnsConflictWhenInsufficientAndKeepsAtomicity()
      throws Exception {
    String email = "recipes-consume-insuff-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#778899");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);

    UUID sufficientProductId = UUID.randomUUID();
    UUID insufficientProductId = UUID.randomUUID();
    insertProduct(
        user.getId(), categoryId, "Oignon", weightTypeId, kgUnitId, sufficientProductId, true);
    insertProduct(
        user.getId(), categoryId, "Sel", weightTypeId, kgUnitId, insufficientProductId, true);
    insertStockItem(user.getId(), sufficientProductId, 2.0);
    insertStockItem(user.getId(), insufficientProductId, 0.200);

    UUID recipeId = insertRecipe(user.getId(), "Soupe", Instant.parse("2026-08-22T12:00:00Z"));
    insertRecipeIngredient(recipeId, sufficientProductId, kgUnitId, 0.500);
    insertRecipeIngredient(recipeId, insufficientProductId, kgUnitId, 0.500);

    mockMvc
        .perform(
            post("/api/recipes/" + recipeId + "/consume")
                .header("Authorization", "Bearer " + token))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.missing.length()").value(0))
        .andExpect(jsonPath("$.insufficient.length()").value(1))
        .andExpect(jsonPath("$.insufficient[0].productId").value(insufficientProductId.toString()))
        .andExpect(jsonPath("$.insufficient[0].required").value(0.5))
        .andExpect(jsonPath("$.insufficient[0].available").value(0.2));

    BigDecimal remainingSufficient =
        jdbcTemplate.queryForObject(
            "select quantity from stock_items where user_id = ? and product_id = ?",
            BigDecimal.class,
            user.getId(),
            sufficientProductId);
    BigDecimal remainingInsufficient =
        jdbcTemplate.queryForObject(
            "select quantity from stock_items where user_id = ? and product_id = ?",
            BigDecimal.class,
            user.getId(),
            insufficientProductId);

    assertThat(remainingSufficient).isEqualByComparingTo("2.000");
    assertThat(remainingInsufficient).isEqualByComparingTo("0.200");
  }

  @Test
  void consumeRecipeWithForceDeductsWhatPossibleSetsInsufficientToZeroAndIgnoresMissing()
      throws Exception {
    String email = "recipes-consume-force-" + UUID.randomUUID() + "@test.fr";
    String token = registerActivateAndLogin(email);
    User user = userRepository.findByEmail(email).orElseThrow();

    UUID categoryId = saveCategory(user, "Recettes", "#8899AA");
    UUID weightTypeId = weightTypeId();
    UUID kgUnitId = kgUnitId(weightTypeId);

    UUID sufficientProductId = UUID.randomUUID();
    UUID insufficientProductId = UUID.randomUUID();
    UUID missingProductId = UUID.randomUUID();
    insertProduct(
        user.getId(), categoryId, "Carotte", weightTypeId, kgUnitId, sufficientProductId, true);
    insertProduct(
        user.getId(),
        categoryId,
        "Pomme de terre",
        weightTypeId,
        kgUnitId,
        insufficientProductId,
        true);
    insertProduct(
        user.getId(), categoryId, "Poireau", weightTypeId, kgUnitId, missingProductId, true);

    insertStockItem(user.getId(), sufficientProductId, 1.0);
    insertStockItem(user.getId(), insufficientProductId, 0.200);
    jdbcTemplate.update(
        "update stock_items set low_threshold = ? where user_id = ? and product_id = ?",
        0.100,
        user.getId(),
        insufficientProductId);

    UUID recipeId = insertRecipe(user.getId(), "Potage", Instant.parse("2026-08-22T13:00:00Z"));
    insertRecipeIngredient(recipeId, sufficientProductId, kgUnitId, 0.400);
    insertRecipeIngredient(recipeId, insufficientProductId, kgUnitId, 0.500);
    insertRecipeIngredient(recipeId, missingProductId, kgUnitId, 0.300);

    mockMvc
        .perform(
            post("/api/recipes/" + recipeId + "/consume")
                .header("Authorization", "Bearer " + token)
                .param("force", "true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.results.length()").value(2))
        .andExpect(jsonPath("$.results[0].productId").value(sufficientProductId.toString()))
        .andExpect(jsonPath("$.results[0].deducted").value(0.4))
        .andExpect(jsonPath("$.results[0].newStockQuantity").value(0.6))
        .andExpect(jsonPath("$.results[0].forced").value(false))
        .andExpect(jsonPath("$.results[1].productId").value(insufficientProductId.toString()))
        .andExpect(jsonPath("$.results[1].deducted").value(0.2))
        .andExpect(jsonPath("$.results[1].newStockQuantity").value(0.0))
        .andExpect(jsonPath("$.results[1].forced").value(true));

    BigDecimal remainingSufficient =
        jdbcTemplate.queryForObject(
            "select quantity from stock_items where user_id = ? and product_id = ?",
            BigDecimal.class,
            user.getId(),
            sufficientProductId);
    BigDecimal remainingInsufficient =
        jdbcTemplate.queryForObject(
            "select quantity from stock_items where user_id = ? and product_id = ?",
            BigDecimal.class,
            user.getId(),
            insufficientProductId);

    Integer shoppingCountForInsufficient =
        jdbcTemplate.queryForObject(
            "select count(*) from shopping_list_items where user_id = ? and product_id = ? and added_automatically = true",
            Integer.class,
            user.getId(),
            insufficientProductId);

    assertThat(remainingSufficient).isEqualByComparingTo("0.600");
    assertThat(remainingInsufficient).isEqualByComparingTo("0.000");
    assertThat(shoppingCountForInsufficient).isEqualTo(1);
  }

  private UUID weightTypeId() {
    return jdbcTemplate.queryForObject(
        "select id from quantity_types where code = ?", UUID.class, "weight");
  }

  private UUID kgUnitId(UUID typeId) {
    return jdbcTemplate.queryForObject(
        "select id from quantity_units where code = ? and quantity_type_id = ?",
        UUID.class,
        "kg",
        typeId);
  }

  private UUID gramUnitId(UUID typeId) {
    return jdbcTemplate.queryForObject(
        "select id from quantity_units where code = ? and quantity_type_id = ?",
        UUID.class,
        "g",
        typeId);
  }

  private UUID literUnitId() {
    return jdbcTemplate.queryForObject(
        "select qu.id from quantity_units qu "
            + "join quantity_types qt on qt.id = qu.quantity_type_id "
            + "where qu.code = ? and qt.code = ?",
        UUID.class,
        "L",
        "liquid");
  }

  private UUID saveCategory(User user, String name, String color) {
    return categoryRepository
        .save(Category.builder().user(user).name(name).color(color).build())
        .getId();
  }

  private void insertProduct(
      UUID userId,
      UUID categoryId,
      String name,
      UUID quantityTypeId,
      UUID unitId,
      UUID productId,
      boolean visible) {
    jdbcTemplate.update(
        "insert into products (id, user_id, category_id, name, quantity_type_id, base_unit_id, is_visible)"
            + " values (?, ?, ?, ?, ?, ?, ?)",
        productId,
        userId,
        categoryId,
        name,
        quantityTypeId,
        unitId,
        visible);
  }

  private void insertStockItem(UUID userId, UUID productId, double quantity) {
    jdbcTemplate.update(
        "insert into stock_items (id, user_id, product_id, quantity, created_at, updated_at)"
            + " values (?, ?, ?, ?, now(), now())",
        UUID.randomUUID(),
        userId,
        productId,
        quantity);
  }

  private UUID insertRecipe(UUID userId, String name, Instant createdAt) {
    UUID recipeId = UUID.randomUUID();
    jdbcTemplate.update(
        "insert into recipes (id, user_id, name, created_at, updated_at) values (?, ?, ?, ?, ?)",
        recipeId,
        userId,
        name,
        Timestamp.from(createdAt),
        Timestamp.from(createdAt));
    return recipeId;
  }

  private void insertRecipeIngredient(UUID recipeId, UUID productId, UUID unitId, double quantity) {
    jdbcTemplate.update(
        "insert into recipe_ingredients (id, recipe_id, product_id, quantity, unit_id) values (?, ?, ?, ?, ?)",
        UUID.randomUUID(),
        recipeId,
        productId,
        quantity,
        unitId);
  }

  private String registerActivateAndLogin(String email) throws Exception {
    mockMvc
        .perform(
            post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of(
                            "email", email,
                            "password", "Password123!",
                            "firstName", "Alice",
                            "lastName", "Dupont"))))
        .andExpect(status().isAccepted());

    User user = userRepository.findByEmail(email).orElseThrow();
    user.setActive(true);
    userRepository.save(user);

    String body =
        mockMvc
            .perform(
                post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        objectMapper.writeValueAsString(
                            Map.of("email", email, "password", "Password123!"))))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();

    return objectMapper.readTree(body).get("accessToken").asText();
  }
}
