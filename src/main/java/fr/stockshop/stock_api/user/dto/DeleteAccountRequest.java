package fr.stockshop.stock_api.user.dto;

/**
 * Confirmation de la suppression du compte. Le mot de passe actuel est exigé pour tout compte qui
 * en possède un : un jeton d'accès volé ne suffit pas à supprimer le compte.
 */
public record DeleteAccountRequest(String currentPassword) {

  // Ne jamais exposer le mot de passe en clair dans les logs
  @Override
  public String toString() {
    return "DeleteAccountRequest[currentPassword=***]";
  }
}
