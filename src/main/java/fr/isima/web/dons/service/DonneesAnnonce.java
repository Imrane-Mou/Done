package fr.isima.web.dons.service;

import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.StatutAnnonce;

import java.util.Set;

/**
 * Contenu d'une annonce transmis au service (création, remplacement complet, ou
 * modification partielle : un champ {@code null} est alors laissé inchangé).
 * Indépendant de la représentation web (formulaire HTML ou JSON).
 */
public record DonneesAnnonce(
        String titre,
        String description,
        Etat etat,
        String codePostal,
        String ville,
        ModeRemise modeRemise,
        Set<String> motsCles,
        StatutAnnonce statut,
        /* Pseudo du bénéficiaire d'une réservation (modification partielle seulement), sinon null. */
        String reservePour,
        /* Identifiant de la catégorie ; null : « Divers » à la création, inchangée ensuite. */
        Long categorie
) {

    /** Sans bénéficiaire de réservation ni catégorie. */
    public DonneesAnnonce(String titre, String description, Etat etat, String codePostal, String ville,
                          ModeRemise modeRemise, Set<String> motsCles, StatutAnnonce statut) {
        this(titre, description, etat, codePostal, ville, modeRemise, motsCles, statut, null, null);
    }
}
