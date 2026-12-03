package fr.isima.web.dons.web.support;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;

import java.util.List;

/**
 * Types de médias gérés par la plateforme : une ressource = une URL,
 * plusieurs représentations choisies par négociation de contenu.
 */
public final class TypesMedias {

    /** Interface web, rendu côté serveur. */
    public static final String HTML = MediaType.TEXT_HTML_VALUE;
    /** Clients programmatiques (SPA/PWA, mobile, CLI). */
    public static final String HAL = "application/hal+json";
    /** HAL + description des écritures possibles ({@code _templates}). */
    public static final String HAL_FORMS = "application/prs.hal-forms+json";
    /** Erreurs normalisées (RFC 9457). */
    public static final String PROBLEM = MediaType.APPLICATION_PROBLEM_JSON_VALUE;

    public static final MediaType HAL_TYPE = MediaType.parseMediaType(HAL);
    public static final MediaType HAL_FORMS_TYPE = MediaType.parseMediaType(HAL_FORMS);

    private static final List<MediaType> FAMILLE_JSON = List.of(
            MediaType.APPLICATION_JSON, HAL_TYPE, HAL_FORMS_TYPE, MediaType.APPLICATION_PROBLEM_JSON);

    private TypesMedias() {
    }

    /**
     * Vrai si la représentation HTML doit être servie pour cette requête, en dehors
     * de Spring MVC (filtres de sécurité, pages d'erreur). Même règle que la
     * négociation des contrôleurs : HTML par défaut ({@code Accept} absent ou
     * {@code *}{@code /*}), sauf si le client préfère strictement une variante JSON
     * ou envoie lui-même du JSON.
     */
    public static boolean prefereHtml(HttpServletRequest requete) {
        String typeContenu = requete.getContentType();
        if (typeContenu != null && estJson(typeContenu)) {
            return false;
        }
        String accept = requete.getHeader(HttpHeaders.ACCEPT);
        if (accept == null || accept.isBlank()) {
            return true;
        }
        try {
            List<MediaType> acceptes = MediaType.parseMediaTypes(accept);
            double qualiteHtml = qualite(acceptes, MediaType.TEXT_HTML);
            double qualiteJson = FAMILLE_JSON.stream().mapToDouble(t -> qualite(acceptes, t)).max().orElse(0);
            return qualiteHtml > 0 && qualiteHtml >= qualiteJson;
        } catch (InvalidMediaTypeException e) {
            return true;
        }
    }

    /**
     * Représentation qui sera servie parmi {@code produits} (dans l'ordre de préférence
     * du serveur) d'après {@code Accept} — même choix que Spring MVC, connu <b>avant</b>
     * de produire la réponse pour calculer son ETag.
     */
    public static MediaType choisir(HttpServletRequest requete, MediaType... produits) {
        String accept = requete.getHeader(HttpHeaders.ACCEPT);
        if (accept == null || accept.isBlank()) {
            return produits[0];
        }
        try {
            List<MediaType> acceptes = MediaType.parseMediaTypes(accept);
            MediaType meilleur = produits[0];
            double meilleureQualite = qualite(acceptes, meilleur);
            for (MediaType produit : produits) {
                double q = qualite(acceptes, produit);
                if (q > meilleureQualite) {
                    meilleur = produit;
                    meilleureQualite = q;
                }
            }
            return meilleur;
        } catch (InvalidMediaTypeException e) {
            return produits[0];
        }
    }

    /**
     * Vrai pour une écriture soumise par un formulaire HTML (éventuellement avec
     * {@code _method}) par un navigateur : la réponse est alors un {@code 303 See Other}
     * (POST-redirect-GET) plutôt qu'un statut d'API.
     */
    public static boolean estSoumissionFormulaire(HttpServletRequest requete) {
        String typeContenu = requete.getContentType();
        if (typeContenu == null) {
            return false;
        }
        try {
            MediaType type = MediaType.parseMediaType(typeContenu);
            boolean formulaire = MediaType.APPLICATION_FORM_URLENCODED.includes(type)
                    || MediaType.MULTIPART_FORM_DATA.includes(type);
            return formulaire && prefereHtml(requete);
        } catch (InvalidMediaTypeException e) {
            return false;
        }
    }

    /**
     * Vrai si {@code Accept} admet {@code type} (absent : tout est admis). La plage la
     * plus spécifique l'emporte : {@code image/png;q=0, *}{@code /*} refuse le PNG.
     */
    public static boolean accepte(HttpServletRequest requete, MediaType type) {
        String accept = requete.getHeader(HttpHeaders.ACCEPT);
        if (accept == null || accept.isBlank()) {
            return true;
        }
        try {
            return qualite(MediaType.parseMediaTypes(accept), type) > 0;
        } catch (InvalidMediaTypeException e) {
            return true;
        }
    }

    public static boolean estJson(String typeContenu) {
        try {
            MediaType type = MediaType.parseMediaType(typeContenu);
            return "json".equals(type.getSubtype()) || type.getSubtype().endsWith("+json");
        } catch (InvalidMediaTypeException e) {
            return false;
        }
    }

    /** Qualité attribuée à {@code cible} : celle de la plage la plus spécifique qui l'inclut (RFC 9110 §12.5.1). */
    private static double qualite(List<MediaType> acceptes, MediaType cible) {
        MediaType meilleure = null;
        for (MediaType plage : acceptes) {
            if (plage.includes(cible) && (meilleure == null || specificite(plage) > specificite(meilleure))) {
                meilleure = plage;
            }
        }
        return meilleure == null ? 0 : meilleure.getQualityValue();
    }

    private static int specificite(MediaType type) {
        if (type.isWildcardType()) {
            return 0;
        }
        return type.isWildcardSubtype() ? 1 : 2;
    }
}
