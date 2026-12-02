package fr.stockshop.stock_api.exception;

import java.util.UUID;
import org.springframework.http.HttpStatus;

public class CategoryDefaultNotDeletableException extends ApiException {

  public CategoryDefaultNotDeletableException(UUID categoryId) {
    super(HttpStatus.CONFLICT.value(), "error.category.defaultNotDeletable", categoryId);
  }
}
