package fr.isima.web.dons.web.jeton;

import java.time.Instant;

/** Jeton émis : à renvoyer dans {@code Authorization: Bearer <jeton>} jusqu'à {@code expireLe}. */
public record ReponseJeton(String jeton, Instant expireLe) {
}
