package fr.isima.web.dons.web.support;

import fr.isima.web.dons.domaine.EntiteBase;
import fr.isima.web.dons.service.VersionAttendue;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.util.DigestUtils;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Validateurs HTTP (ETag, Last-Modified) et requêtes conditionnelles.
 * <ul>
 *   <li><b>ressource unique</b> : ETag <b>fort</b> dérivé de {@code @Version},
 *       incrémentée par Hibernate à chaque écriture — calculable sans sérialiser
 *       la représentation (contrairement à {@code ShallowEtagHeaderFilter}) ;</li>
 *   <li><b>collection</b> : ETag <b>faible</b> ({@code W/}), empreinte des
 *       couples id:version de la page, du total, du type de média et des filtres ;</li>
 *   <li><b>écriture</b> : {@code If-Match} obligatoire ({@code 428} sinon), la
 *       version est comparée dans la transaction ({@code 412} si périmée).</li>
 * </ul>
 * Le type de média entre dans l'ETag : les représentations HTML et HAL d'une même
 * URL diffèrent. L'{@link EmpreinteDeploiement} y entre aussi : un déploiement qui
 * change la représentation (gabarit, feuille de style, liens) change l'ETag, même
 * si les données sont identiques. {@code If-Match} n'en tient pas compte (seule la
 * version compte) : une écriture préparée avant un déploiement reste acceptée.
 * <p>
 * Une page HTML servie à un utilisateur connecté contient son jeton CSRF (formulaire
 * de déconnexion de la barre de navigation, formulaires d'action). Ce jeton est
 * renouvelé à la connexion et à la déconnexion : l'ETag de la page en dépend donc
 * (suffixe {@code -c} + empreinte), sinon un {@code 304} ferait réafficher des
 * formulaires refusés à l'envoi ({@code 403}). {@code Last-Modified}, qui ne peut pas
 * refléter ce renouvellement, n'est alors pas émis.
 */
public final class Conditionnel {

    /**
     * {@code "type-id-version[-variante]"} ; les ETag faibles ne valent jamais pour {@code If-Match}.
     * Identifiant et version ont au plus 18 chiffres, ce qui tient toujours dans un {@code long} :
     * un nombre plus long ne désigne aucune version ({@code 412}) au lieu de provoquer une erreur 500.
     */
    private static final Pattern ETAG_FORT = Pattern.compile("\"([a-z]+)-(\\d{1,18})-(\\d{1,18})(?:-[a-z0-9-]+)?\"");

    private Conditionnel() {
    }

    // ---------------------------------------------------------------- calcul

    /**
     * ETag fort d'une ressource unique : type + id + version JPA + type de média +
     * empreinte de déploiement — {@code "annonce-42-7-hal-3fa9c1d2"}.
     */
    public static String etagRessource(String type, Long id, long version, MediaType media) {
        return etagRessource(type, id, version, variante(media));
    }

    /** @param variante type de média et, le cas échéant, perspective de l'appelant ({@code "hal-p"}) */
    public static String etagRessource(String type, Long id, long version, String variante) {
        return etagImmuable(type, id, version, variante + "-" + EmpreinteDeploiement.valeur());
    }

    /**
     * ETag d'un contenu qui ne dépend pas de l'application (octets d'une photo) :
     * sans empreinte de déploiement, il reste valable d'une version à l'autre.
     */
    public static String etagImmuable(String type, Long id, long version, String variante) {
        return "\"" + type + "-" + id + "-" + version + "-" + variante + "\"";
    }

    /** ETag faible : MD5 de l'empreinte des données, complétée par celle du déploiement. */
    public static String etagFaible(String empreinteDonnees) {
        String empreinte = empreinteDonnees + "|deploiement=" + EmpreinteDeploiement.valeur();
        return "W/\"" + DigestUtils.md5DigestAsHex(empreinte.getBytes(StandardCharsets.UTF_8)) + "\"";
    }

    /** ETag faible d'une collection : empreinte MD5 de (ids, versions, total, média, filtres). */
    public static String etagCollection(Page<? extends EntiteBase> page, MediaType media, String requeteNormalisee) {
        return etagCollection(page, variante(media), requeteNormalisee);
    }

    public static String etagCollection(Page<? extends EntiteBase> page, String variante, String requeteNormalisee) {
        StringBuilder empreinte = new StringBuilder();
        page.forEach(e -> empreinte.append(e.getId()).append(':').append(e.getVersion()).append(';'));
        empreinte.append("|total=").append(page.getTotalElements())
                .append('|').append(variante)
                .append('|').append(requeteNormalisee);
        return etagFaible(empreinte.toString());
    }

    /** Date de dernière modification d'une page : la plus récente de ses éléments. */
    public static <T> Instant derniereModification(Page<T> page, Function<T, Instant> date) {
        return page.stream().map(date).filter(Objects::nonNull).max(Instant::compareTo).orElse(null);
    }

    /** Paramètres de requête triés (noms et valeurs) : deux écritures équivalentes d'une URL ont le même ETag. */
    public static String requeteNormalisee(HttpServletRequest requete) {
        Map<String, String[]> parametres = new TreeMap<>(requete.getParameterMap());
        return parametres.entrySet().stream()
                .map(e -> e.getKey() + "=" + Arrays.stream(e.getValue()).sorted().collect(Collectors.joining(",")))
                .collect(Collectors.joining("&"));
    }

    /** Suffixe d'ETag d'un type de média. */
    public static String variante(MediaType media) {
        if (TypesMedias.HAL_FORMS_TYPE.isCompatibleWith(media)) {
            return "hal-forms";
        }
        if (TypesMedias.HAL_TYPE.isCompatibleWith(media)) {
            return "hal";
        }
        if (MediaType.TEXT_HTML.isCompatibleWith(media)) {
            return "html";
        }
        return media.getSubtype().replaceAll("[^a-z0-9]+", "-");
    }

    // --------------------------------------------------------------- lecture

    /** @return vrai si {@code 304 Not Modified} a été écrit : le contrôleur doit alors retourner {@code null} */
    public static boolean nonModifie(ServletWebRequest requete, String etag, Instant derniereModif) {
        return nonModifie(requete, etag, derniereModif, null);
    }

    /**
     * Évalue {@code If-None-Match} puis {@code If-Modified-Since} (RFC 9110 §13.2.2).
     * ETag et Last-Modified sont posés dans tous les cas (Last-Modified excepté pour la
     * page HTML d'un utilisateur connecté, cf. la description de la classe) ; la politique de cache
     * l'est aussi sur la réponse {@code 304}, comme l'exige RFC 9110 §15.4.5 (sur
     * une réponse {@code 200}, c'est le contrôleur qui la pose avec le corps).
     */
    public static boolean nonModifie(ServletWebRequest requete, String etag, Instant derniereModif,
                                     CacheControl cache) {
        String jetonCsrf = empreinteJetonCsrf(requete.getRequest());
        boolean nonModifie = jetonCsrf == null
                ? requete.checkNotModified(etag, millisecondes(derniereModif))
                : requete.checkNotModified(avecJetonCsrf(etag, jetonCsrf), -1);
        HttpServletResponse reponse = requete.getResponse();
        if (nonModifie && reponse != null && cache != null) {
            reponse.setHeader(HttpHeaders.CACHE_CONTROL, cache.getHeaderValue());
        }
        return nonModifie;
    }

    /**
     * Ajuste les validateurs posés par {@link #nonModifie} si la représentation
     * finalement produite correspond à une version plus récente (écriture concurrente
     * entre l'évaluation et le chargement).
     */
    public static void actualiser(ServletWebRequest requete, String etag, Instant derniereModif) {
        HttpServletResponse reponse = requete.getResponse();
        if (reponse != null) {
            String jetonCsrf = empreinteJetonCsrf(requete.getRequest());
            reponse.setHeader(HttpHeaders.ETAG, jetonCsrf == null ? etag : avecJetonCsrf(etag, jetonCsrf));
            if (derniereModif != null && jetonCsrf == null) {
                reponse.setDateHeader(HttpHeaders.LAST_MODIFIED, millisecondes(derniereModif));
            }
        }
    }

    /**
     * Empreinte du jeton CSRF que contiendra la représentation : page HTML (gestionnaire
     * qui produit {@code text/html}) d'un utilisateur connecté. {@code null} sinon — une
     * représentation HAL n'a pas de formulaire, et la page d'un visiteur anonyme n'affiche
     * aucun formulaire protégé.
     */
    private static String empreinteJetonCsrf(HttpServletRequest requete) {
        if (requete.getUserPrincipal() == null || !produitDuHtml(requete)
                || !(requete.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken jeton)) {
            return null;
        }
        return DigestUtils.md5DigestAsHex(jeton.getToken().getBytes(StandardCharsets.UTF_8)).substring(0, 8);
    }

    private static boolean produitDuHtml(HttpServletRequest requete) {
        return requete.getAttribute(HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE) instanceof Set<?> types
                && types.stream().anyMatch(t -> t instanceof MediaType m && MediaType.TEXT_HTML.equalsTypeAndSubtype(m));
    }

    /** {@code "annonce-42-7-html-p"} → {@code "annonce-42-7-html-p-c1a2b3c4"} (fort ou faible). */
    private static String avecJetonCsrf(String etag, String empreinte) {
        return etag.substring(0, etag.length() - 1) + "-c" + empreinte + "\"";
    }

    /** Politique de cache d'une réponse {@code 200} rendue par une vue (pas de {@code ResponseEntity}). */
    public static void cache(ServletWebRequest requete, CacheControl cache) {
        HttpServletResponse reponse = requete.getResponse();
        if (reponse != null) {
            reponse.setHeader(HttpHeaders.CACHE_CONTROL, cache.getHeaderValue());
        }
    }

    /** Pose ETag et (s'il est connu) Last-Modified sur une réponse d'écriture. */
    public static <B extends ResponseEntity.HeadersBuilder<B>> B validateurs(B reponse, String etag, Instant derniereModif) {
        reponse.eTag(etag);
        if (derniereModif != null) {
            reponse.lastModified(derniereModif);
        }
        return reponse;
    }

    /** {@code Last-Modified} a une précision d'une seconde. */
    public static long millisecondes(Instant instant) {
        return instant == null ? -1 : instant.truncatedTo(ChronoUnit.SECONDS).toEpochMilli();
    }

    // -------------------------------------------------------------- écriture

    /**
     * Versions acceptées par l'écriture d'après {@code If-Match}.
     * L'ETag de n'importe quelle représentation de la version courante convient
     * (HTML, HAL, HAL-FORMS…) : la précondition porte sur l'état de la ressource.
     *
     * @throws PreconditionRequiseException {@code 428} si l'en-tête est absent
     */
    public static VersionAttendue versionAttendue(HttpServletRequest requete, String type, Long id) {
        List<String> valeurs = Collections.list(requete.getHeaders(HttpHeaders.IF_MATCH)).stream()
                .flatMap(v -> Arrays.stream(v.split(",")))
                .map(String::strip)
                .filter(v -> !v.isEmpty())
                .toList();
        if (valeurs.isEmpty()) {
            throw new PreconditionRequiseException();
        }
        if (valeurs.contains("*")) {
            return VersionAttendue.QUELCONQUE;
        }
        Set<Long> versions = new HashSet<>();
        for (String valeur : valeurs) {
            Matcher m = ETAG_FORT.matcher(valeur);
            if (m.matches() && m.group(1).equals(type) && Long.parseLong(m.group(2)) == id) {
                versions.add(Long.parseLong(m.group(3)));
            }
        }
        return VersionAttendue.parmi(versions);
    }

    /**
     * Écriture qui ne peut écraser aucune donnée (ajout d'une photo, par exemple) :
     * {@code If-Match} est facultatif, mais vérifié s'il est présent ({@code 412}).
     */
    public static VersionAttendue versionAttendueFacultative(HttpServletRequest requete, String type, Long id) {
        return requete.getHeader(HttpHeaders.IF_MATCH) == null
                ? VersionAttendue.QUELCONQUE : versionAttendue(requete, type, id);
    }
}
