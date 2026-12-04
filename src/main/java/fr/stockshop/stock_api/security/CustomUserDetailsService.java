package fr.stockshop.stock_api.security;

import fr.stockshop.stock_api.common.util.EmailNormalizer;
import fr.stockshop.stock_api.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

  private final UserRepository userRepository;

  @Override
  public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
    return userRepository
        .findByEmail(EmailNormalizer.normalize(email))
        .orElseThrow(() -> new UsernameNotFoundException("Utilisateur introuvable : " + email));
  }
}
