package fr.isima.web.dons.web.support;

import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.TransitionInterditeException;
import fr.isima.web.dons.service.DoublonException;
import fr.isima.web.dons.service.PhotoInvalideException;
import fr.isima.web.dons.service.PhotoTropVolumineuseException;
import fr.isima.web.dons.service.RessourceIntrouvableException;
import fr.isima.web.dons.service.VersionPerimeeException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.PropertyAccessException;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.util.ClassUtils;
import org.springframework.util.ObjectUtils;
import org.springframework.validation.BindingErrorProcessor;
import org.springframework.validation.BindingResult;
import org.springframework.validation.DefaultBindingErrorProcessor;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.io.IOException;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Traduction des exceptions en réponses d'erreur <b>RFC 9457</b>
 * ({@code application/problem+json}) : {@code type} (documentation de l'erreur),
 * {@code title} et {@code detail} en français, {@code instance}, jamais mises en cache.
 * <p>
 * Une seule logique, deux représentations : si le client préfère le HTML, le même
 * problème est transmis à {@link GestionnaireErreursHtml} qui rend la page d'erreur.
 * <p>
 * {@code AccessDeniedException} n'est volontairement pas traitée ici : elle remonte à
 * la chaîne de sécurité, qui répond {@code 401} (ou redirige vers la connexion) pour
 * un anonyme et {@code 403} pour un utilisateur connecté.
 */
@RestControllerAdvice
public class GestionnaireErreurs extends ResponseEntityExceptionHandler {

    /** Attribut de requête portant le problème vers la page d'erreur HTML. */
    public static final String ATTRIBUT_PROBLEME = GestionnaireErreurs.class.getName() + ".probleme";

    /** Longueur au-delà de laquelle une valeur refusée est abrégée dans le message. */
    private static final int VALEUR_CITEE_MAX = 40;

    /**
     * Erreur de liaison d'un champ ({@code ?etats=FOO}) : message en français au lieu du
     * message technique de Spring, qui cite les types Java et les annotations JPA.
     */
    private static final BindingErrorProcessor ERREURS_DE_LIAISON = new DefaultBindingErrorProcessor() {
        @Override
        public void processPropertyAccessException(PropertyAccessException e, BindingResult resultat) {
            String champ = e.getPropertyName();
            if (champ == null) {
                super.processPropertyAccessException(e, resultat);
                return;
            }
            String message = e instanceof TypeMismatchException incompatible
                    ? messageConversion(incompatible) : "valeur invalide";
            FieldError erreur = new FieldError(resultat.getObjectName(), champ, valeurCitee(e.getValue()), true,
                    resultat.resolveMessageCodes(e.getErrorCode(), champ),
                    getArgumentsForBindError(resultat.getObjectName(), champ), message);
            erreur.wrap(e);
            resultat.addError(erreur);
        }
    };

    // ------------------------------------------------- erreurs de conversion

    /**
     * Une valeur qui ne se convertit pas (« abc » pour un nombre, « FOO » pour un état)
     * reçoit le même message en français dans le problème JSON et sous le champ du
     * formulaire HTML.
     */
    @InitBinder
    public void traduireErreursDeConversion(WebDataBinder liaison) {
        liaison.setBindingErrorProcessor(ERREURS_DE_LIAISON);
    }

    /**
     * {@code « abc » n'est pas un nombre entier valide}, ou pour une énumération
     * {@code « FOO » n'est pas une valeur reconnue (valeurs possibles : NEUF, …)}.
     */
    static String messageConversion(TypeMismatchException e) {
        Object valeur = e.getValue();
        Class<?> attendu = e.getRequiredType();
        for (Throwable cause = e.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof ConversionFailedException echec) {
                // Pour une liste (?etats=NEUF&etats=FOO), l'élément fautif et son type.
                valeur = echec.getValue();
                attendu = echec.getTargetType().getObjectType();
                break;
            }
        }
        String citee = "« " + valeurCitee(valeur) + " »";
        if (attendu != null && attendu.isEnum()) {
            return citee + " n'est pas une valeur reconnue (valeurs possibles : "
                   + Arrays.stream(attendu.getEnumConstants()).map(c -> ((Enum<?>) c).name())
                           .collect(Collectors.joining(", ")) + ")";
        }
        Class<?> type = attendu == null ? Object.class : ClassUtils.resolvePrimitiveIfNecessary(attendu);
        if (type == Long.class || type == Integer.class || type == Short.class || type == BigInteger.class) {
            return citee + " n'est pas un nombre entier valide";
        }
        if (Number.class.isAssignableFrom(type)) {
            return citee + " n'est pas un nombre valide";
        }
        if (type == Boolean.class) {
            return citee + " n'est ni true ni false";
        }
        return citee + " n'est pas une valeur valide";
    }

    /** Valeur refusée, abrégée : elle est renvoyée au client, pas besoin de la recopier entière. */
    private static String valeurCitee(Object valeur) {
        String texte = ObjectUtils.isArray(valeur)
                ? String.join(", ", Arrays.stream(ObjectUtils.toObjectArray(valeur)).map(String::valueOf).toList())
                : String.valueOf(valeur);
        return texte.length() <= VALEUR_CITEE_MAX ? texte : texte.substring(0, VALEUR_CITEE_MAX) + "…";
    }

    // ------------------------------------------------------------- métier

    @ExceptionHandler(RessourceIntrouvableException.class)
    public ResponseEntity<Object> introuvable(RessourceIntrouvableException e, HttpServletRequest requete,
                                              HttpServletResponse reponse) throws IOException {
        return repondre(HttpStatus.NOT_FOUND, "introuvable", "Ressource introuvable", e.getMessage(),
                Map.of(), requete, reponse);
    }

    @ExceptionHandler(RegleMetierException.class)
    public ResponseEntity<Object> regleMetier(RegleMetierException e, HttpServletRequest requete,
                                              HttpServletResponse reponse) throws IOException {
        return repondre(HttpStatus.UNPROCESSABLE_ENTITY, "regle-metier", "Règle métier non respectée",
                e.getMessage(), Map.of(), requete, reponse);
    }

    @ExceptionHandler(TransitionInterditeException.class)
    public ResponseEntity<Object> transitionInterdite(TransitionInterditeException e, HttpServletRequest requete,
                                                      HttpServletResponse reponse) throws IOException {
        return repondre(HttpStatus.CONFLICT, "transition-interdite", "Changement de statut impossible",
                e.getMessage(), Map.of("depuis", e.getDepuis(), "vers", e.getVers()), requete, reponse);
    }

    /**
     * Verrou optimiste (version changée entre lecture et écriture), mais aussi verrou
     * pessimiste non obtenu à temps ou interblocage ({@code SELECT … FOR UPDATE} des
     * catégories) : un conflit passager entre requêtes simultanées, pas une erreur serveur.
     */
    @ExceptionHandler(ConcurrencyFailureException.class)
    public ResponseEntity<Object> conflitConcurrent(ConcurrencyFailureException e, HttpServletRequest requete,
                                                    HttpServletResponse reponse) throws IOException {
        return repondre(HttpStatus.CONFLICT, "conflit-concurrent", "Modification concurrente",
                "La ressource a été modifiée par une autre requête au même moment : relisez-la puis réessayez.",
                Map.of(), requete, reponse);
    }

    @ExceptionHandler(VersionPerimeeException.class)
    public ResponseEntity<Object> versionPerimee(VersionPerimeeException e, HttpServletRequest requete,
                                                 HttpServletResponse reponse) throws IOException {
        return repondre(HttpStatus.PRECONDITION_FAILED, "precondition-echouee", "Version périmée", e.getMessage(),
                Map.of(), requete, reponse);
    }

    @ExceptionHandler(PhotoInvalideException.class)
    public ResponseEntity<Object> photoInvalide(PhotoInvalideException e, HttpServletRequest requete,
                                                HttpServletResponse reponse) throws IOException {
        return repondre(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "photo-invalide", "Photo non reconnue", e.getMessage(),
                Map.of(), requete, reponse);
    }

    @ExceptionHandler(PhotoTropVolumineuseException.class)
    public ResponseEntity<Object> photoTropVolumineuse(PhotoTropVolumineuseException e, HttpServletRequest requete,
                                                       HttpServletResponse reponse) throws IOException {
        return repondre(HttpStatus.PAYLOAD_TOO_LARGE, "trop-volumineux", "Contenu trop volumineux", e.getMessage(),
                Map.of(), requete, reponse);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> doublon(DataIntegrityViolationException e, HttpServletRequest requete,
                                          HttpServletResponse reponse) throws IOException {
        if (e instanceof DoublonException doublon) {
            return repondre(HttpStatus.CONFLICT, "doublon", "Valeur déjà utilisée", doublon.getMessage(),
                    Map.of("champ", doublon.getChamp()), requete, reponse);
        }
        return repondre(HttpStatus.CONFLICT, "doublon", "Conflit avec une donnée existante",
                "L'opération enfreint une contrainte d'unicité ou d'intégrité.", Map.of(), requete, reponse);
    }

    // --------------------------------------------- exceptions de Spring MVC

    /**
     * Point de passage commun de toutes les erreurs Spring MVC (400, 404, 405, 406,
     * 415, 428…) : type, titre et détail homogènes avec les erreurs métier.
     */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object corps, HttpHeaders entetes,
                                                             HttpStatusCode statut, WebRequest requeteWeb) {
        HttpServletRequest requete = ((ServletWebRequest) requeteWeb).getRequest();
        HttpServletResponse reponse = ((ServletWebRequest) requeteWeb).getResponse();
        HttpStatus statutHttp = HttpStatus.valueOf(statut.value());
        // Pour une ErrorResponse, la classe parente transmet un corps nul et ne le
        // complète que dans sa propre version de cette méthode : on le reprend ici.
        ProblemDetail fourni = corps instanceof ProblemDetail p ? p
                : e instanceof ErrorResponse reponseErreur ? reponseErreur.getBody() : null;
        String detail = fourni != null && fourni.getDetail() != null ? fourni.getDetail() : e.getMessage();
        String code = code(e, statutHttp);
        String titre = titre(e, statutHttp, fourni);
        Map<String, Object> proprietes = new java.util.LinkedHashMap<>();
        BindingResult erreurs = e instanceof MethodArgumentNotValidException m ? m.getBindingResult()
                : e instanceof org.springframework.validation.BindException b ? b.getBindingResult() : null;
        if (erreurs != null) {
            proprietes.put("erreurs", erreursDeChamps(erreurs));
            detail = "La requête contient des données invalides : voir « erreurs ».";
        }
        if (e instanceof TypeMismatchException incompatible) {
            // Paramètre de chemin ou de requête (/annonces/abc) : message en français.
            String nom = incompatible.getPropertyName();
            detail = (nom == null ? "Valeur invalide : " : "Paramètre « " + nom + " » invalide : ")
                     + messageConversion(incompatible) + ".";
        }
        if (e instanceof MaxUploadSizeExceededException) {
            // Formulaire multipart refusé avant le contrôleur (spring.servlet.multipart.max-file-size).
            detail = PhotoTropVolumineuseException.MESSAGE;
        }
        if (e instanceof HttpMediaTypeNotAcceptableException nonAcceptable) {
            detail = "Aucune représentation ne correspond à l'en-tête Accept. Représentations disponibles : "
                     + nonAcceptable.getSupportedMediaTypes().stream().map(MediaType::toString)
                             .collect(Collectors.joining(", "));
        }
        try {
            return repondre(statutHttp, code, titre, detail, proprietes, entetes, requete, reponse);
        } catch (IOException ioe) {
            throw new IllegalStateException(ioe);
        }
    }

    private static String code(Exception e, HttpStatus statut) {
        if (e instanceof PreconditionRequiseException) {
            return "precondition-requise";
        }
        return switch (statut) {
            case BAD_REQUEST -> "validation";
            case NOT_FOUND -> "introuvable";
            case METHOD_NOT_ALLOWED -> "methode-non-autorisee";
            case NOT_ACCEPTABLE -> "representation-indisponible";
            case UNSUPPORTED_MEDIA_TYPE -> "type-non-supporte";
            case PAYLOAD_TOO_LARGE -> "trop-volumineux";
            case PRECONDITION_REQUIRED -> "precondition-requise";
            default -> "erreur-" + statut.value();
        };
    }

    private static String titre(Exception e, HttpStatus statut, ProblemDetail fourni) {
        if (e instanceof PreconditionRequiseException && fourni != null && fourni.getTitle() != null) {
            return fourni.getTitle();
        }
        return switch (statut) {
            case BAD_REQUEST -> "Requête invalide";
            case NOT_FOUND -> "Ressource introuvable";
            case METHOD_NOT_ALLOWED -> "Méthode non autorisée";
            case NOT_ACCEPTABLE -> "Représentation indisponible";
            case UNSUPPORTED_MEDIA_TYPE -> "Type de contenu non pris en charge";
            case PAYLOAD_TOO_LARGE -> "Contenu trop volumineux";
            case PRECONDITION_REQUIRED -> "Précondition requise";
            default -> statut.getReasonPhrase();
        };
    }

    private static List<Map<String, String>> erreursDeChamps(BindingResult resultat) {
        return resultat.getFieldErrors().stream()
                .map(erreur -> Map.of("champ", erreur.getField(),
                        "message", erreur.getDefaultMessage() == null ? "valeur invalide" : erreur.getDefaultMessage()))
                .toList();
    }

    // ------------------------------------------------------------ réponse

    /**
     * Problème RFC 9457 pour un client d'API ; pour un navigateur, renvoi vers la page
     * d'erreur HTML ({@code sendError}) portant le même problème.
     */
    private ResponseEntity<Object> repondre(HttpStatus statut, String code, String titre, String detail,
                                            Map<String, Object> proprietes, HttpServletRequest requete,
                                            HttpServletResponse reponse) throws IOException {
        return repondre(statut, code, titre, detail, proprietes, HttpHeaders.EMPTY, requete, reponse);
    }

    /** @param entetes en-têtes imposés par l'erreur (ex. {@code Allow} sur un {@code 405}), conservés */
    private ResponseEntity<Object> repondre(HttpStatus statut, String code, String titre, String detail,
                                            Map<String, Object> proprietes, HttpHeaders entetes,
                                            HttpServletRequest requete, HttpServletResponse reponse) throws IOException {
        ProblemDetail probleme = EcrivainProbleme.creer(requete, statut, code, titre, detail);
        proprietes.forEach(probleme::setProperty);
        if (TypesMedias.prefereHtml(requete) && reponse != null && !reponse.isCommitted()) {
            entetes.forEach((nom, valeurs) -> valeurs.forEach(valeur -> reponse.addHeader(nom, valeur)));
            requete.setAttribute(ATTRIBUT_PROBLEME, probleme);
            reponse.sendError(statut.value(), detail);
            return null;
        }
        return ResponseEntity.status(statut)
                .headers(entetes)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .cacheControl(CacheControl.noStore())
                .body(probleme);
    }

    /** Utilisé par la page d'erreur pour les erreurs survenues hors de Spring MVC. */
    static ProblemDetail problemeGenerique(HttpServletRequest requete, HttpStatus statut, String message) {
        String detail = message == null || message.isBlank() ? statut.getReasonPhrase() : message;
        return EcrivainProbleme.creer(requete, statut, code(new RuntimeException(), statut), titre(new RuntimeException(),
                statut, null), detail);
    }
}
