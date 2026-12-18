package fr.isima.web.dons.config;

import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.web.annonce.FormulaireAnnonce;
import fr.isima.web.dons.web.annonce.ModificationAnnonce;
import fr.isima.web.dons.web.support.FiltreMandataire;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.hateoas.LinkRelation;
import org.springframework.hateoas.config.EnableHypermediaSupport.HypermediaType;
import org.springframework.hateoas.config.EnableHypermediaSupport;
import org.springframework.hateoas.mediatype.hal.HalConfiguration;
import org.springframework.hateoas.mediatype.hal.forms.HalFormsConfiguration;
import org.springframework.hateoas.mediatype.hal.forms.HalFormsOptions;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

import static org.springframework.web.accept.ContentNegotiationStrategy.MEDIA_TYPE_ALL_LIST;

/**
 * Négociation de contenu : <b>une ressource = une URL, plusieurs représentations</b>,
 * choisies uniquement par l'en-tête {@code Accept} (ni extension {@code .json}, ni
 * paramètre {@code ?format=}). HTML par défaut ; HAL et HAL-FORMS pour les clients
 * programmatiques ({@code application/json} est servi en HAL).
 */
@Configuration(proxyBeanMethods = false)
@EnableHypermediaSupport(type = {HypermediaType.HAL, HypermediaType.HAL_FORMS})
public class ConfigurationWeb implements WebMvcConfigurer {

    /**
     * Valeurs possibles des propriétés énumérées des affordances HAL-FORMS
     * ({@code "options": {"inline": [...]}}) : un client peut construire ses
     * listes de choix sans connaître les énumérations du serveur.
     */
    /**
     * HAL : {@code application/json} reste un alias de HAL (un client naïf reçoit du HAL
     * valide) ; {@code curies} et {@code photo} sont toujours rendus sous forme de
     * tableau (même forme qu'il y ait une photo ou plusieurs).
     */
    @Bean
    HalConfiguration configurationHal() {
        return new HalConfiguration()
                .withMediaType(MediaType.APPLICATION_JSON)
                .withRenderSingleLinksFor(LinkRelation.of("curies"), HalConfiguration.RenderSingleLinks.AS_ARRAY)
                .withRenderSingleLinksFor(LinkRelation.of("photo"), HalConfiguration.RenderSingleLinks.AS_ARRAY);
    }

    @Bean
    HalFormsConfiguration configurationHalForms(HalConfiguration configurationHal) {
        HalFormsConfiguration configuration = new HalFormsConfiguration(configurationHal);
        for (Class<?> type : List.of(FormulaireAnnonce.class, ModificationAnnonce.class)) {
            configuration = configuration
                    .withOptions(type, "etat", m -> HalFormsOptions.inline((Object[]) Etat.values()))
                    .withOptions(type, "modeRemise", m -> HalFormsOptions.inline((Object[]) ModeRemise.values()))
                    .withOptions(type, "statut", m -> HalFormsOptions.inline((Object[]) StatutAnnonce.values()));
        }
        return configuration;
    }

    /**
     * En-têtes du mandataire inverse, appliqués en tout premier (la sécurité lit l'adresse du
     * client, les liens l'hôte public) et aussi lors des répartitions d'erreur et asynchrones,
     * comme le ferait {@code server.forward-headers-strategy: framework} — mais pour les seuls
     * mandataires de confiance.
     */
    @Bean
    FilterRegistrationBean<FiltreMandataire> filtreMandataire(ProprietesApplication proprietes) {
        FilterRegistrationBean<FiltreMandataire> enregistrement =
                new FilterRegistrationBean<>(new FiltreMandataire(proprietes.getProxy().getAdressesDeConfiance()));
        enregistrement.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        enregistrement.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return enregistrement;
    }

    /**
     * Sans préférence exprimée ({@code Accept} absent ou {@code *}{@code /*}) : HTML,
     * sauf si la requête transporte elle-même du JSON — c'est alors un client d'API
     * (ex. {@code curl -d '{...}' /jetons}), qui reçoit du JSON. Les sondes
     * {@code /actuator/**} du répartiteur de charge gardent leur représentation JSON.
     */
    @Override
    public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
        configurer.favorParameter(false)
                .ignoreAcceptHeader(false)
                .defaultContentTypeStrategy(requete -> {
                    HttpServletRequest http = requete.getNativeRequest(HttpServletRequest.class);
                    if (http != null && http.getRequestURI().startsWith(http.getContextPath() + "/actuator")) {
                        return MEDIA_TYPE_ALL_LIST;
                    }
                    String typeContenu = requete.getHeader(HttpHeaders.CONTENT_TYPE);
                    return typeContenu != null && TypesMedias.estJson(typeContenu)
                            ? List.of(MediaType.APPLICATION_JSON)
                            : List.of(MediaType.TEXT_HTML);
                });
    }
}
