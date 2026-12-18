package fr.isima.web.dons.config;

import jakarta.annotation.PostConstruct;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Propriétés propres à l'application (préfixe {@code app}). Validées au démarrage :
 * en profil {@code prod}, la clé de développement des jetons est refusée.
 */
@Validated
@ConfigurationProperties(prefix = "app")
public class ProprietesApplication implements EnvironmentAware {

    /** Valeur par défaut de développement de {@code app.securite.cle-secrete} (cf. application.yml). */
    public static final String CLE_DE_DEVELOPPEMENT = "cle-de-developpement-a-ne-jamais-utiliser-en-production";

    private Environment environnement;

    @Override
    public void setEnvironment(Environment environnement) {
        this.environnement = environnement;
    }

    /**
     * Refuse de démarrer en production avec la clé de développement : elle est publique
     * (dans le dépôt), n'importe qui pourrait forger des jetons.
     */
    @PostConstruct
    void verifier() {
        boolean production = environnement != null && environnement.acceptsProfiles(Profiles.of("prod"));
        if (production && (securite.getCleSecrete() == null || CLE_DE_DEVELOPPEMENT.equals(securite.getCleSecrete()))) {
            throw new IllegalStateException("Profil prod : définissez la variable d'environnement CLE_SECRETE "
                    + "(au moins 32 octets aléatoires) ; la clé de développement est refusée.");
        }
    }

    @Valid
    private final Securite securite = new Securite();

    @Valid
    private final Notifications notifications = new Notifications();

    private final Proxy proxy = new Proxy();

    private final Cors cors = new Cors();

    public Securite getSecurite() {
        return securite;
    }

    public Notifications getNotifications() {
        return notifications;
    }

    public Proxy getProxy() {
        return proxy;
    }

    public Cors getCors() {
        return cors;
    }

    /**
     * Mandataires inverses de confiance : les en-têtes {@code X-Forwarded-*} et {@code Forwarded}
     * d'une connexion venant de l'une de ces adresses sont appliqués ; ceux de toute autre
     * connexion sont supprimés (cf. {@code FiltreMandataire}).
     */
    public static class Proxy {

        /** Adresses ou plages CIDR, IPv4 ou IPv6 ; par défaut la boucle locale et les réseaux privés. */
        private List<String> adressesDeConfiance = new ArrayList<>(List.of(
                "127.0.0.0/8", "::1", "10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "fc00::/7"));

        public List<String> getAdressesDeConfiance() {
            return adressesDeConfiance;
        }

        public void setAdressesDeConfiance(List<String> adressesDeConfiance) {
            this.adressesDeConfiance = adressesDeConfiance;
        }
    }

    /** CORS : origines autorisées à appeler l'API depuis un navigateur. Vide (par défaut) : désactivé. */
    public static class Cors {

        /** Origines exactes, par exemple {@code https://client.exemple.fr}. */
        private List<String> originesAutorisees = new ArrayList<>();

        public List<String> getOriginesAutorisees() {
            return originesAutorisees;
        }

        public void setOriginesAutorisees(List<String> originesAutorisees) {
            this.originesAutorisees = originesAutorisees;
        }
    }

    public static class Securite {

        /** Clé HMAC-SHA256 des jetons (≥ 32 octets) ; fournie par CLE_SECRETE en production. */
        @NotBlank
        private String cleSecrete;

        /** Durée de validité d'un jeton. */
        @NotNull
        private Duration dureeJeton = Duration.ofHours(1);

        /** Attribut {@code Secure} du cookie de jeton (vrai derrière HTTPS, en production). */
        private boolean cookieSecurise;

        @Valid
        private final Connexions connexions = new Connexions();

        public Connexions getConnexions() {
            return connexions;
        }

        public String getCleSecrete() {
            return cleSecrete;
        }

        public void setCleSecrete(String cleSecrete) {
            this.cleSecrete = cleSecrete;
        }

        public Duration getDureeJeton() {
            return dureeJeton;
        }

        public void setDureeJeton(Duration dureeJeton) {
            this.dureeJeton = dureeJeton;
        }

        public boolean isCookieSecurise() {
            return cookieSecurise;
        }

        public void setCookieSecurise(boolean cookieSecurise) {
            this.cookieSecurise = cookieSecurise;
        }
    }

    /** Limitation des tentatives de connexion (compteurs en mémoire, propres à chaque instance). */
    public static class Connexions {

        /** Échecs tolérés dans la fenêtre avant verrouillage. */
        @Min(1)
        private int maxEchecs = 5;

        /** Durée pendant laquelle les échecs s'accumulent. */
        @NotNull
        private Duration fenetre = Duration.ofMinutes(10);

        /** Durée de verrouillage une fois la limite atteinte. */
        @NotNull
        private Duration blocage = Duration.ofMinutes(5);

        /** Nombre maximal de clés suivies (borne la mémoire). */
        @Min(1)
        private int capacite = 10_000;

        public int getMaxEchecs() {
            return maxEchecs;
        }

        public void setMaxEchecs(int maxEchecs) {
            this.maxEchecs = maxEchecs;
        }

        public Duration getFenetre() {
            return fenetre;
        }

        public void setFenetre(Duration fenetre) {
            this.fenetre = fenetre;
        }

        public Duration getBlocage() {
            return blocage;
        }

        public void setBlocage(Duration blocage) {
            this.blocage = blocage;
        }

        public int getCapacite() {
            return capacite;
        }

        public void setCapacite(int capacite) {
            this.capacite = capacite;
        }
    }

    public static class Notifications {

        /**
         * Vrai (par défaut) : les notifications sont enregistrées et diffusées hors du fil de la
         * requête, après validation de sa transaction (cf. {@code ConfigurationNotifications}).
         */
        private boolean asynchrones = true;

        @Valid
        private final Rattrapage rattrapage = new Rattrapage();

        private final Email email = new Email();

        public boolean isAsynchrones() {
            return asynchrones;
        }

        public void setAsynchrones(boolean asynchrones) {
            this.asynchrones = asynchrones;
        }

        public Rattrapage getRattrapage() {
            return rattrapage;
        }

        public Email getEmail() {
            return email;
        }
    }

    /** Envoi des notifications par courriel (SMTP : {@code spring.mail.*}). Désactivé par défaut. */
    public static class Email {

        /** Vrai pour envoyer un courriel en plus de la notification enregistrée. */
        private boolean actif;

        /** Adresse d'expédition ({@code From}). Obligatoire si {@code actif}. */
        private String expediteur;

        /** Adresse publique de l'application, base des liens du courriel. Obligatoire si {@code actif}. */
        private String urlBase;

        public boolean isActif() {
            return actif;
        }

        public void setActif(boolean actif) {
            this.actif = actif;
        }

        public String getExpediteur() {
            return expediteur;
        }

        public void setExpediteur(String expediteur) {
            this.expediteur = expediteur;
        }

        public String getUrlBase() {
            return urlBase;
        }

        public void setUrlBase(String urlBase) {
            this.urlBase = urlBase;
        }
    }

    public static class Rattrapage {

        /** À n'activer que sur une seule instance. */
        private boolean actif;

        @NotNull
        private Duration periode = Duration.ofMinutes(5);

        public boolean isActif() {
            return actif;
        }

        public void setActif(boolean actif) {
            this.actif = actif;
        }

        public Duration getPeriode() {
            return periode;
        }

        public void setPeriode(Duration periode) {
            this.periode = periode;
        }
    }
}
