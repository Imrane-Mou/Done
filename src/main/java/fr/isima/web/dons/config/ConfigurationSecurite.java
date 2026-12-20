package fr.isima.web.dons.config;

import fr.isima.web.dons.domaine.Role;
import fr.isima.web.dons.securite.AuthentificationLimitee;
import fr.isima.web.dons.securite.CookieJeton;
import fr.isima.web.dons.securite.FiltreJeton;
import fr.isima.web.dons.securite.GestionnaireAccesRefuse;
import fr.isima.web.dons.securite.LimiteurConnexions;
import fr.isima.web.dons.securite.PointEntreeNegocie;
import fr.isima.web.dons.securite.ServiceDetailsUtilisateur;
import fr.isima.web.dons.securite.ServiceJeton;
import fr.isima.web.dons.web.jeton.ControleurJeton;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.security.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.web.PathPatternRequestMatcherBuilderFactoryBean;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ContentSecurityPolicyHeaderWriter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Chaîne de filtres de sécurité <b>sans état</b> : aucune session HTTP n'est
 * créée ni consultée, n'importe quelle instance peut donc traiter n'importe
 * quelle requête (pas d'affinité de session pour le répartiteur de charge).
 * <ul>
 *   <li>authentification par jeton signé (en-tête {@code Bearer} ou cookie) ;</li>
 *   <li>pas de {@code formLogin} (il crée une session) ni de cache de requête ;</li>
 *   <li>CSRF par cookie ({@code CookieCsrfTokenRepository}) pour les requêtes du
 *       navigateur, exempté pour celles qui ne peuvent pas être forgées par un site tiers ;</li>
 *   <li>politique de sécurité du contenu restreinte à la même origine, référent limité
 *       à la même origine ;</li>
 *   <li>CORS désactivé, sauf pour les origines de {@code app.cors.origines-autorisees}.</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class ConfigurationSecurite {

    /** Chemins publics en lecture (GET et HEAD). */
    private static final String[] LECTURE_PUBLIQUE = {
            "/", "/annonces", "/annonces/**", "/categories", "/categories/**", "/lots", "/lots/**", "/utilisateurs/**",
            "/avis/**", "/mots-cles", "/zones", "/documentation", "/documentation/**", "/inscription", "/connexion",
            "/css/**", "/js/**", "/favicon.ico", "/error"
    };

    /**
     * Les gabarits n'ont ni script, ni style, ni gestionnaire d'événement en ligne, et ne
     * chargent rien d'un autre site : tout est restreint à la même origine. Une balise
     * injectée ne pourrait ni exécuter de script, ni poster un formulaire ailleurs, ni
     * faire encadrer la page.
     */
    static final String POLITIQUE_DE_CONTENU = "default-src 'self'; object-src 'none'; base-uri 'self'; "
            + "form-action 'self'; frame-ancestors 'none'";

    /** Formulaires HTML d'écriture : réservés aux utilisateurs connectés. */
    private static final String[] FORMULAIRES_AUTHENTIFIES = {
            "/annonces/nouvelle", "/annonces/{id}/editer", "/lots/nouveau", "/lots/{id}/editer"
    };

    @Bean
    PasswordEncoder encodeurMotDePasse() {
        return new BCryptPasswordEncoder(12);
    }

    /** Correspondance des chemins par {@code PathPattern}, indépendante des servlets (console H2). */
    @Bean
    static PathPatternRequestMatcherBuilderFactoryBean correspondanceParMotifs() {
        return new PathPatternRequestMatcherBuilderFactoryBean();
    }

    /** Compteurs d'échecs de connexion (en mémoire, propres à l'instance). */
    @Bean
    LimiteurConnexions limiteurConnexions(ProprietesApplication proprietes) {
        ProprietesApplication.Connexions c = proprietes.getSecurite().getConnexions();
        return new LimiteurConnexions(c.getMaxEchecs(), c.getFenetre(), c.getBlocage(), c.getCapacite(),
                Clock.systemUTC());
    }

    /**
     * Vérifie pseudo + mot de passe (BCrypt) : {@code POST /jetons} et HTTP Basic, avec limitation
     * des tentatives (les deux chemins permettent de deviner un mot de passe).
     */
    @Bean
    AuthenticationManager gestionnaireAuthentification(ServiceDetailsUtilisateur serviceDetails,
                                                       PasswordEncoder encodeur,
                                                       LimiteurConnexions limiteur) {
        DaoAuthenticationProvider fournisseur = new DaoAuthenticationProvider(serviceDetails);
        fournisseur.setPasswordEncoder(encodeur);
        return new AuthentificationLimitee(new ProviderManager(fournisseur), limiteur);
    }

    @Bean
    SecurityFilterChain chaineDeFiltres(HttpSecurity http,
                                        ServiceJeton serviceJeton,
                                        ServiceDetailsUtilisateur serviceDetails,
                                        CookieJeton cookieJeton,
                                        PointEntreeNegocie pointEntreeNegocie,
                                        AuthenticationManager gestionnaireAuthentification,
                                        GestionnaireAccesRefuse gestionnaireAccesRefuse,
                                        ProprietesApplication proprietes,
                                        @Value("${spring.h2.console.enabled:false}") boolean consoleH2)
            throws Exception {
        // Instancié ici (et non déclaré comme bean) pour ne pas être enregistré une seconde
        // fois comme filtre de servlet hors de la chaîne de sécurité.
        FiltreJeton filtreJeton = new FiltreJeton(serviceJeton, serviceDetails, cookieJeton, pointEntreeNegocie);

        // Lax plutôt que Strict : le cookie suit une navigation venue d'un autre site, sans quoi
        // la page d'arrivée poserait un nouveau jeton et invaliderait les formulaires déjà
        // ouverts dans d'autres onglets. Il n'accompagne pas un POST venu d'ailleurs.
        CookieCsrfTokenRepository depotCsrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        depotCsrf.setCookieCustomizer(c -> c.sameSite("Lax"));

        // HTTP Basic doit passer par le même gestionnaire (donc la même limitation) que POST /jetons.
        http.authenticationManager(gestionnaireAuthentification)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(c -> c.requestCache(new NullRequestCache()))
                .csrf(c -> c.csrfTokenRepository(depotCsrf)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        // Authentification par jeton : chaque requête « s'authentifie », ce qui
                        // déclencherait le renouvellement du jeton CSRF à CHAQUE requête (image,
                        // feuille de style…) et invaliderait les formulaires déjà affichés. Il
                        // n'est renouvelé qu'à la connexion et à la déconnexion (ControleurJeton).
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())
                        .ignoringRequestMatchers(ControleurJeton.MATCHER_BEARER, ControleurJeton.MATCHER_JSON,
                                ControleurJeton.MATCHER_SANS_JETON))
                .headers(h -> h
                        .addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                                consoleH2 ? new NegatedRequestMatcher(PathRequest.toH2Console()) : AnyRequestMatcher.INSTANCE,
                                new ContentSecurityPolicyHeaderWriter(POLITIQUE_DE_CONTENU)))
                        // Le formulaire d'envoi de photos porte le jeton CSRF dans son URL, qui
                        // devient celle de la page affichée en cas d'erreur (413, 400) : l'en-tête
                        // Referer ne doit pas la transmettre à un autre site.
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.SAME_ORIGIN)))
                // Confort pour curl / CLI ; le point d'entrée négocié remplace le défi Basic.
                .httpBasic(b -> b.authenticationEntryPoint(pointEntreeNegocie))
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .addFilterBefore(filtreJeton, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(pointEntreeNegocie)
                        .accessDeniedHandler(gestionnaireAccesRefuse))
                .authorizeHttpRequests(a -> {
                    a.dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll();
                    // OPTIONS décrit les méthodes d'une ressource (Allow) sans rien exécuter ni exposer :
                    // public, y compris pour une ressource protégée.
                    a.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll();
                    if (consoleH2) {
                        a.requestMatchers(PathRequest.toH2Console()).permitAll();
                    }
                    a.requestMatchers(lecture(FORMULAIRES_AUTHENTIFIES)).authenticated();
                    a.requestMatchers(lecture(LECTURE_PUBLIQUE)).permitAll();
                    a.requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                            // Métriques (mémoire, requêtes, pool de connexions…) : administrateur seulement.
                            .requestMatchers("/actuator/metrics", "/actuator/metrics/**").hasRole(Role.ADMIN.name())
                            .requestMatchers(HttpMethod.POST, "/utilisateurs", "/jetons").permitAll()
                            .requestMatchers(HttpMethod.DELETE, "/jetons").permitAll()
                            .anyRequest().authenticated();
                });

        List<String> origines = proprietes.getCors().getOriginesAutorisees().stream()
                .map(String::strip).filter(o -> !o.isEmpty()).toList();
        if (origines.isEmpty()) {
            // Sans origine autorisée, le filtre CORS n'aurait rien à permettre et ajouterait
            // Vary: Origin à toutes les réponses, ce qui fragmenterait les caches.
            http.cors(AbstractHttpConfigurer::disable);
        } else {
            http.cors(c -> c.configurationSource(cors(origines)));
        }

        if (consoleH2) {
            // Développement uniquement : la console H2 s'affiche dans des cadres et poste ses propres formulaires.
            http.csrf(c -> c.ignoringRequestMatchers(PathRequest.toH2Console()))
                    .headers(h -> h.frameOptions(f -> f.sameOrigin()));
        }
        return http.build();
    }

    /**
     * Client web servi par une autre origine : jeton {@code Bearer} (jamais de cookie, donc
     * pas d'{@code Access-Control-Allow-Credentials} ; le CSRF reste sans objet), écritures
     * conditionnelles ({@code If-Match}) et lecture des validateurs et de {@code Location}.
     */
    private static CorsConfigurationSource cors(List<String> origines) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(origines);
        configuration.setAllowedMethods(List.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, HttpHeaders.ACCEPT,
                HttpHeaders.IF_MATCH, HttpHeaders.IF_NONE_MATCH, HttpHeaders.IF_MODIFIED_SINCE));
        configuration.setExposedHeaders(List.of(HttpHeaders.ETAG, HttpHeaders.LAST_MODIFIED, HttpHeaders.LOCATION,
                HttpHeaders.RETRY_AFTER));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    /** Lecture = GET ou HEAD (un cache ou une sonde peut n'émettre que HEAD). */
    private static RequestMatcher lecture(String... motifs) {
        PathPatternRequestMatcher.Builder motif = PathPatternRequestMatcher.withDefaults();
        List<RequestMatcher> correspondances = new ArrayList<>();
        for (String chemin : motifs) {
            correspondances.add(motif.matcher(HttpMethod.GET, chemin));
            correspondances.add(motif.matcher(HttpMethod.HEAD, chemin));
        }
        return new OrRequestMatcher(correspondances);
    }
}
