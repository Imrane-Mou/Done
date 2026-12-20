package fr.isima.web.dons.securite;

import fr.isima.web.dons.web.support.EcrivainProbleme;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.RequestPath;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

/**
 * Réponse à une requête non authentifiée, négociée comme le reste de l'application :
 * <ul>
 *   <li>navigateur ⇒ {@code 303 See Other} vers {@code /connexion?retour=…} ;</li>
 *   <li>client d'API ⇒ {@code 401} + {@code WWW-Authenticate: Bearer} + {@code application/problem+json} ;</li>
 *   <li>URL qu'aucun contrôleur ne traite ⇒ {@code 404}, comme pour un utilisateur connecté,
 *       plutôt qu'une invitation à se connecter suivie d'une page introuvable. Le refus reste
 *       le même : la requête n'atteint aucun contrôleur, seule la réponse change.</li>
 * </ul>
 * Aucun défi {@code Basic} n'est jamais émis : un navigateur n'affiche donc pas de
 * fenêtre d'authentification et ne mémorise pas d'identifiants Basic, ce qui permet
 * d'exempter les requêtes portant un en-tête {@code Authorization} de la protection CSRF.
 */
@Component
public class PointEntreeNegocie implements AuthenticationEntryPoint {

    static final String ROYAUME = "Bearer realm=\"plateforme-dons\"";

    private final EcrivainProbleme ecrivain;

    /** Contrôleurs de l'application et points d'accès de supervision (résolus à la demande). */
    private final ObjectProvider<RequestMappingInfoHandlerMapping> correspondances;

    public PointEntreeNegocie(EcrivainProbleme ecrivain,
                              ObjectProvider<RequestMappingInfoHandlerMapping> correspondances) {
        this.ecrivain = ecrivain;
        this.correspondances = correspondances;
    }

    @Override
    public void commence(HttpServletRequest requete, HttpServletResponse reponse,
                         AuthenticationException exception) throws IOException {
        if (exception instanceof TropDeTentativesException limite) {
            reponse.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(secondes(limite)));
            ecrivain.ecrire(requete, reponse, HttpStatus.TOO_MANY_REQUESTS, "trop-de-tentatives",
                    "Trop de tentatives de connexion",
                    "Trop d'échecs de connexion ; réessayez dans " + secondes(limite) + " secondes.");
            return;
        }
        if (exception instanceof InsufficientAuthenticationException && !existeUnControleur(requete)) {
            reponse.sendError(HttpStatus.NOT_FOUND.value());
            return;
        }
        if (TypesMedias.prefereHtml(requete) && !(exception instanceof JetonInvalideException)) {
            rediriger(requete, reponse);
            return;
        }
        String defi = exception instanceof JetonInvalideException
                ? ROYAUME + ", error=\"invalid_token\", error_description=\"" + exception.getMessage() + "\""
                : ROYAUME;
        reponse.setHeader(HttpHeaders.WWW_AUTHENTICATE, defi);
        String detail = exception instanceof JetonInvalideException
                ? exception.getMessage() + ". Obtenez un nouveau jeton par POST /jetons."
                : "Cette ressource exige une authentification : obtenez un jeton par POST /jetons "
                  + "puis envoyez-le dans l'en-tête Authorization: Bearer.";
        ecrivain.ecrire(requete, reponse, HttpStatus.UNAUTHORIZED, "authentification-requise",
                "Authentification requise", detail);
    }

    /**
     * Vrai si un contrôleur traite cette URL, même s'il refuserait la méthode, les types de
     * média ou les paramètres de la requête. Dans le doute, vrai : la réponse reste alors
     * l'invitation à s'authentifier.
     */
    private boolean existeUnControleur(HttpServletRequest requete) {
        RequestPath precedent = (RequestPath) requete.getAttribute(ServletRequestPathUtils.PATH_ATTRIBUTE);
        try {
            ServletRequestPathUtils.parseAndCache(requete);
            return correspondances.orderedStream().anyMatch(correspondance -> {
                try {
                    return correspondance.getHandler(requete) != null;
                } catch (Exception refusDuControleur) {
                    return true;
                }
            });
        } catch (RuntimeException cheminIllisible) {
            return true;
        } finally {
            ServletRequestPathUtils.setParsedRequestPath(precedent, requete);
        }
    }

    /** Délai d'attente en secondes entières, arrondi au-dessus (au moins 1). */
    public static long secondes(TropDeTentativesException exception) {
        return Math.max(1, (exception.delai().toMillis() + 999) / 1000);
    }

    private static void rediriger(HttpServletRequest requete, HttpServletResponse reponse) {
        UriComponentsBuilder cible = ServletUriComponentsBuilder.fromContextPath(requete).path("/connexion");
        if (HttpMethod.GET.matches(requete.getMethod())) {
            String chemin = requete.getRequestURI().substring(requete.getContextPath().length());
            String retour = requete.getQueryString() == null ? chemin : chemin + "?" + requete.getQueryString();
            // encode() avant l'expansion : la valeur est encodée intégralement (&, =, ? compris)
            cible.queryParam("retour", "{retour}");
            reponse.setHeader(HttpHeaders.LOCATION, cible.encode().buildAndExpand(retour).toUriString());
        } else {
            reponse.setHeader(HttpHeaders.LOCATION, cible.toUriString());
        }
        reponse.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        reponse.setStatus(HttpStatus.SEE_OTHER.value());
    }
}
