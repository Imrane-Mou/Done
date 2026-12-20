package fr.isima.web.dons.web.jeton;

import fr.isima.web.dons.securite.CookieJeton;
import fr.isima.web.dons.securite.PointEntreeNegocie;
import fr.isima.web.dons.securite.ServiceJeton;
import fr.isima.web.dons.securite.TropDeTentativesException;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.web.support.EcrivainProbleme;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;

/**
 * Authentification sans état : {@code POST /jetons} échange pseudo + mot de passe
 * contre un jeton signé (corps JSON <b>et</b> cookie) ; {@code DELETE /jetons}
 * expire le cookie. Aucun état serveur n'est créé ni à nettoyer.
 */
@Controller
public class ControleurJeton {

    /**
     * Requêtes portant leurs identifiants dans l'en-tête {@code Authorization}
     * ({@code Bearer}, ou {@code Basic} pour la CLI) : un navigateur ne les ajoute
     * jamais de lui-même (aucun défi Basic n'est émis), elles sont donc exemptées de CSRF.
     */
    public static final RequestMatcher MATCHER_BEARER = requete -> {
        String entete = requete.getHeader(HttpHeaders.AUTHORIZATION);
        return entete != null
                && (entete.regionMatches(true, 0, "Bearer ", 0, 7) || entete.regionMatches(true, 0, "Basic ", 0, 6));
    };

    /**
     * Corps JSON : un site tiers ne peut pas en émettre sans requête de contrôle CORS
     * préalable (type non « simple »), refusée faute d'origine autorisée ; une origine de
     * {@code app.cors.origines-autorisees} n'obtient jamais l'envoi des cookies
     * (pas d'{@code Access-Control-Allow-Credentials}). Exemptées de CSRF.
     */
    public static final RequestMatcher MATCHER_JSON = requete ->
            requete.getContentType() != null && TypesMedias.estJson(requete.getContentType());

    /**
     * Requêtes sans cookie de jeton : aucun crédit implicite qu'un site tiers pourrait
     * détourner, donc rien à protéger — sauf la connexion elle-même ({@code POST /jetons},
     * protégée contre la « CSRF de connexion »). Un client d'API anonyme reçoit ainsi
     * un {@code 401} explicite plutôt qu'un {@code 403} CSRF.
     */
    public static final RequestMatcher MATCHER_SANS_JETON = requete ->
            CookieJeton.lire(requete).isEmpty()
                    && !("POST".equals(requete.getMethod())
                         && "/jetons".equals(requete.getRequestURI().substring(requete.getContextPath().length())));

    /** Nom du cookie de {@code CookieCsrfTokenRepository}. */
    static final String COOKIE_CSRF = "XSRF-TOKEN";

    private final AuthenticationManager gestionnaireAuthentification;
    private final ServiceJeton serviceJeton;
    private final CookieJeton cookieJeton;

    public ControleurJeton(AuthenticationManager gestionnaireAuthentification, ServiceJeton serviceJeton,
                           CookieJeton cookieJeton) {
        this.gestionnaireAuthentification = gestionnaireAuthentification;
        this.serviceJeton = serviceJeton;
        this.cookieJeton = cookieJeton;
    }

    /** Client programmatique : {@code 201} + {@code {jeton, expireLe}} + {@code Set-Cookie}. */
    @PostMapping(value = "/jetons", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> creer(@Valid @RequestBody DemandeJeton demande, HttpServletRequest requete) {
        return authentifier(demande, requete)
                .<ResponseEntity<?>>map(utilisateur -> jetonCree(utilisateur, requete))
                .orElseGet(() -> refus(requete));
    }

    /**
     * Formulaire HTML de {@code /connexion} : {@code 303 See Other} vers {@code retour}
     * (ou {@code /moi}) avec le cookie ; en cas d'échec, retour au formulaire.
     */
    @PostMapping(value = "/jetons", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<?> creerDepuisFormulaire(@Valid DemandeJeton demande, BindingResult erreurs,
                                                   @RequestParam(name = "retour", required = false) String retour,
                                                   HttpServletRequest requete) {
        boolean navigateur = TypesMedias.prefereHtml(requete);
        Optional<UtilisateurAuthentifie> utilisateur =
                erreurs.hasErrors() ? Optional.empty() : authentifier(demande, requete);
        if (utilisateur.isEmpty()) {
            if (navigateur) {
                return voirAutre(retourConnexion(cheminLocal(retour))).build();
            }
            return erreurs.hasErrors() ? ResponseEntity.badRequest().build() : refus(requete);
        }
        if (!navigateur) {
            return jetonCree(utilisateur.get(), requete);
        }
        String jeton = serviceJeton.emettre(utilisateur.get());
        String destination = Optional.ofNullable(cheminLocal(retour)).orElse("/moi");
        return voirAutre(URI.create(ServletUriComponentsBuilder.fromCurrentContextPath().toUriString() + destination))
                .header(HttpHeaders.SET_COOKIE, cookieJeton.creer(jeton, serviceJeton.getDuree(), requete))
                .header(HttpHeaders.SET_COOKIE, expirerJetonCsrf(requete))
                .build();
    }

    /** Déconnexion : cookie expiré ; {@code 204}, ou {@code 303} vers l'accueil depuis un formulaire. */
    @DeleteMapping("/jetons")
    public ResponseEntity<Void> supprimer(HttpServletRequest requete) {
        ResponseEntity.BodyBuilder reponse = TypesMedias.estSoumissionFormulaire(requete)
                ? voirAutre(ServletUriComponentsBuilder.fromCurrentContextPath().path("/")
                        .queryParam("message", "deconnexion").build().toUri())
                : ResponseEntity.status(HttpStatus.NO_CONTENT).cacheControl(CacheControl.noStore());
        return reponse.header(HttpHeaders.SET_COOKIE, cookieJeton.expirer(requete))
                .header(HttpHeaders.SET_COOKIE, expirerJetonCsrf(requete))
                .build();
    }

    /** Affordance HTML : formulaire de connexion (il poste sur {@code /jetons}). */
    @GetMapping(value = "/connexion", produces = MediaType.TEXT_HTML_VALUE)
    public String connexionHtml(@RequestParam(name = "retour", required = false) String retour, Model modele,
                                HttpServletResponse reponse) {
        reponse.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
        modele.addAttribute("retour", cheminLocal(retour));
        return "utilisateur/connexion";
    }

    /** {@link TropDeTentativesException} n'est pas capturée : voir {@link #tropDeTentatives}. */
    private Optional<UtilisateurAuthentifie> authentifier(DemandeJeton demande, HttpServletRequest requete) {
        var identifiants = UsernamePasswordAuthenticationToken.unauthenticated(
                demande.pseudoNormalise(), demande.getMotDePasse());
        identifiants.setDetails(new WebAuthenticationDetailsSource().buildDetails(requete));
        try {
            var authentification = gestionnaireAuthentification.authenticate(identifiants);
            return Optional.of((UtilisateurAuthentifie) authentification.getPrincipal());
        } catch (TropDeTentativesException e) {
            throw e;
        } catch (AuthenticationException e) {
            return Optional.empty();
        }
    }

    /**
     * Verrouillage après trop d'échecs : {@code 429} + {@code Retry-After}, ou retour au formulaire
     * (avec message) pour un navigateur qui soumet le formulaire de connexion.
     */
    @ExceptionHandler(TropDeTentativesException.class)
    ResponseEntity<?> tropDeTentatives(TropDeTentativesException exception, HttpServletRequest requete) {
        if (TypesMedias.estSoumissionFormulaire(requete)) {
            return voirAutre(retourConnexion(cheminLocal(requete.getParameter("retour")), "trop-de-tentatives"))
                    .build();
        }
        long secondes = PointEntreeNegocie.secondes(exception);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(secondes))
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(EcrivainProbleme.creer(requete, HttpStatus.TOO_MANY_REQUESTS, "trop-de-tentatives",
                        "Trop de tentatives de connexion",
                        "Trop d'échecs de connexion ; réessayez dans " + secondes + " secondes."));
    }

    private ResponseEntity<ReponseJeton> jetonCree(UtilisateurAuthentifie utilisateur, HttpServletRequest requete) {
        String jeton = serviceJeton.emettre(utilisateur);
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookieJeton.creer(jeton, serviceJeton.getDuree(), requete))
                .header(HttpHeaders.SET_COOKIE, expirerJetonCsrf(requete))
                .body(new ReponseJeton(jeton, serviceJeton.expirationDe(jeton)));
    }

    /**
     * Le jeton CSRF change à la connexion et à la déconnexion (et seulement là : cf.
     * {@code ConfigurationSecurite}) : son cookie est expiré, la page suivante en pose
     * un nouveau. Un jeton connu avant la connexion ne sert donc plus après.
     * Même nom et même chemin que ceux de {@code CookieCsrfTokenRepository}.
     */
    static String expirerJetonCsrf(HttpServletRequest requete) {
        String chemin = requete.getContextPath().isEmpty() ? "/" : requete.getContextPath();
        return ResponseCookie.from(COOKIE_CSRF, "").path(chemin).maxAge(0).build().toString();
    }

    private static ResponseEntity<ProblemDetail> refus(HttpServletRequest requete) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"plateforme-dons\"")
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(EcrivainProbleme.creer(requete, HttpStatus.UNAUTHORIZED, "identifiants-invalides",
                        "Identifiants invalides", "Pseudo ou mot de passe incorrect."));
    }

    private static ResponseEntity.BodyBuilder voirAutre(URI cible) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(cible).cacheControl(CacheControl.noStore());
    }

    /** Formulaire de connexion avec le motif d'échec ; {@code retour} est encodé intégralement. */
    private static URI retourConnexion(String retour) {
        return retourConnexion(retour, "identifiants");
    }

    private static URI retourConnexion(String retour, String motif) {
        var cible = ServletUriComponentsBuilder.fromCurrentContextPath().path("/connexion")
                .queryParam("erreur", motif);
        if (retour == null) {
            return cible.build().toUri();
        }
        return cible.queryParam("retour", "{retour}").encode().buildAndExpand(retour).toUri();
    }

    /**
     * N'accepte qu'un chemin local déjà encodé ({@code /…}) : pas de redirection
     * ouverte vers un autre site, ni d'URI mal formée.
     */
    static String cheminLocal(String retour) {
        if (retour == null || !retour.startsWith("/") || retour.startsWith("//") || retour.contains("\\")) {
            return null;
        }
        try {
            URI uri = new URI(retour);
            return uri.isAbsolute() || uri.getRawAuthority() != null ? null : retour;
        } catch (URISyntaxException e) {
            return null;
        }
    }
}
