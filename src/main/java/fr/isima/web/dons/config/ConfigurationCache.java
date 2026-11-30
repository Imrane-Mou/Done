package fr.isima.web.dons.config;

import org.springframework.http.CacheControl;

import java.time.Duration;

/**
 * Politiques de cache nommées, appliquées systématiquement (pas au cas par cas).
 * <table>
 *   <tr><td>{@link #PUBLIC_COURT}</td><td>annonces, lots, profils publics (appelant anonyme)</td></tr>
 *   <tr><td>{@link #PUBLIC_LONG}</td><td>mots-clés, zones</td></tr>
 *   <tr><td>{@link #PUBLIC_TRES_LONG}</td><td>documentation des relations, photos d'une annonce publique
 *       (immuables : un remplacement crée une nouvelle URL)</td></tr>
 *   <tr><td>{@link #PRIVE}</td><td>{@code /moi/**}, {@code /conversations/**}, toute représentation personnalisée,
 *       photos d'un brouillon</td></tr>
 *   <tr><td>{@link #AUCUN}</td><td>{@code /jetons}, {@code /actuator/**}, erreurs</td></tr>
 * </table>
 * Les ressources statiques ({@code /css/**}) sont servies avec une URL versionnée
 * par empreinte et {@code max-age=365d} (cf. {@code spring.web.resources.*}).
 */
public final class ConfigurationCache {

    /** {@code public, max-age=30, must-revalidate} */
    public static final CacheControl PUBLIC_COURT =
            CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic().mustRevalidate();

    /** {@code public, max-age=3600} */
    public static final CacheControl PUBLIC_LONG = CacheControl.maxAge(Duration.ofHours(1)).cachePublic();

    /** {@code public, max-age=86400, immutable} */
    public static final CacheControl PUBLIC_TRES_LONG =
            CacheControl.maxAge(Duration.ofDays(1)).cachePublic().immutable();

    /** {@code no-cache, private, must-revalidate} : cache du seul client, revalidé à chaque usage. */
    public static final CacheControl PRIVE = CacheControl.noCache().cachePrivate().mustRevalidate();

    /** {@code no-store} */
    public static final CacheControl AUCUN = CacheControl.noStore();

    private ConfigurationCache() {
    }

    /**
     * Lecture d'une ressource publique : la représentation d'un appelant authentifié
     * est personnalisée (affordances, favoris) et ne doit jamais entrer dans un
     * cache partagé.
     */
    public static CacheControl pourLecturePublique(boolean authentifie) {
        return authentifie ? PRIVE : PUBLIC_COURT;
    }
}
