package fr.stockshop.stock_api.user.mapper;

import fr.stockshop.stock_api.user.dto.UserProfileResponse;
import fr.stockshop.stock_api.user.entity.User;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {

  public UserProfileResponse toProfileResponse(User user) {
    return new UserProfileResponse(
        user.getId(),
        user.getEmail(),
        user.getFirstName(),
        user.getLastName(),
        user.getAvatarUrl(),
        user.getTheme(),
        user.getExpirationAlertDays(),
        user.getPasswordHash() != null);
  }
}
