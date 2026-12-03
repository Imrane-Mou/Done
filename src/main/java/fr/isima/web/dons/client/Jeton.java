package fr.isima.web.dons.client;

import java.time.Instant;

/** Jeton d'authentification délivré par le serveur et son instant d'expiration. */
public record Jeton(String valeur, Instant expireLe) {
}
