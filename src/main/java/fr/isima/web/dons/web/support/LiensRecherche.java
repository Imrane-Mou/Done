package fr.isima.web.dons.web.support;

import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.web.annonce.ControleurAnnonce;
import org.springframework.web.util.UriComponentsBuilder;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;

/**
 * Traduction d'un {@link CritereRecherche} en paramètres de {@code GET /annonces}
 * (mêmes noms que les champs) : le résultat d'une recherche sauvegardée est, par
 * construction, la collection {@code /annonces} filtrée par les mêmes critères.
 */
public final class LiensRecherche {

    private LiensRecherche() {
    }

    /** URL absolue de {@code /annonces?…} pour ces critères. */
    public static String annonces(CritereRecherche criteres) {
        return avecCriteres(linkTo(ControleurAnnonce.class).toUriComponentsBuilder(), criteres);
    }

    /**
     * Ajoute les critères à une URL. {@code build().encode()} encode chaque valeur comme
     * paramètre de requête : un {@code &} ou un {@code =} saisi dans le texte ne casse pas l'URL.
     */
    public static String avecCriteres(UriComponentsBuilder url, CritereRecherche c) {
        if (c.getTexte() != null) {
            url.queryParam("texte", c.getTexte());
        }
        if (c.getCodePostal() != null) {
            url.queryParam("codePostal", c.getCodePostal());
        }
        if (c.getDepartement() != null) {
            url.queryParam("departement", c.getDepartement());
        }
        c.getEtats().forEach(etat -> url.queryParam("etats", etat.name()));
        if (c.getModeRemise() != null) {
            url.queryParam("modeRemise", c.getModeRemise().name());
        }
        c.getMotsCles().forEach(motCle -> url.queryParam("motsCles", motCle));
        if (c.getUniquementEnLot() != null) {
            url.queryParam("uniquementEnLot", c.getUniquementEnLot());
        }
        if (c.getCategorie() != null) {
            url.queryParam("categorie", c.getCategorie());
        }
        return url.build().encode().toUriString();
    }
}
