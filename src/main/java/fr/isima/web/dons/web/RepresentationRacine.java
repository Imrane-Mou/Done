package fr.isima.web.dons.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.hateoas.RepresentationModel;

/**
 * Point d'entrée hypermédia ({@code GET /}) : un client n'a besoin de connaître que
 * cette URL ; toutes les autres se découvrent par les liens et affordances.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RepresentationRacine extends RepresentationModel<RepresentationRacine> {

    private final String nom = "Plateforme de dons";
    private final String description =
            "Dons d'objets entre particuliers : annonces, lots, recherches sauvegardées, favoris et messagerie.";
    private final String utilisateur;

    public RepresentationRacine(String utilisateur) {
        this.utilisateur = utilisateur;
    }

    public String getNom() {
        return nom;
    }

    public String getDescription() {
        return description;
    }

    /** Pseudo de l'appelant authentifié, absent pour un anonyme. */
    public String getUtilisateur() {
        return utilisateur;
    }
}
