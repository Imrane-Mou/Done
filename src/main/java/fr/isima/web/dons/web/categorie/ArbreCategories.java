package fr.isima.web.dons.web.categorie;

import fr.isima.web.dons.domaine.Categorie;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Hiérarchie des catégories prête à afficher : chaque catégorie principale, par ordre
 * alphabétique, suivie de ses sous-catégories.
 *
 * @param empreinte condensé (hexadécimal) des identifiants et versions de toutes les
 *                  catégories : à inclure dans l'ETag de toute page qui affiche cette
 *                  hiérarchie (sélecteur, liste) ; il change à chaque écriture
 */
public record ArbreCategories(List<Branche> branches, String empreinte) {

    /**
     * @param racineProposee la catégorie principale peut-elle elle-même être choisie ?
     *                       (non, dans un formulaire d'annonce, si elle est fermée et que
     *                       seule une de ses sous-catégories est proposée)
     */
    public record Branche(CategorieDto racine, boolean racineProposee, List<CategorieDto> sousCategories) {
    }

    /** @param categories toutes les catégories, triées par nom, parentes chargées */
    public static ArbreCategories de(List<Categorie> categories) {
        Map<Long, List<CategorieDto>> enfants = new LinkedHashMap<>();
        List<CategorieDto> racines = new ArrayList<>();
        for (Categorie categorie : categories) {
            CategorieDto dto = CategorieDto.de(categorie);
            if (dto.parentId() == null) {
                racines.add(dto);
            } else {
                enfants.computeIfAbsent(dto.parentId(), id -> new ArrayList<>()).add(dto);
            }
        }
        List<Branche> branches = racines.stream()
                .map(r -> new Branche(r, true, List.copyOf(enfants.getOrDefault(r.id(), List.of()))))
                .toList();
        String versions = categories.stream().map(c -> c.getId() + ":" + c.getVersion())
                .collect(Collectors.joining(","));
        String empreinte = DigestUtils.md5DigestAsHex(versions.getBytes(StandardCharsets.UTF_8)).substring(0, 12);
        return new ArbreCategories(branches, empreinte);
    }

    /** Ordre d'affichage : chaque catégorie principale suivie de ses sous-catégories. */
    public List<CategorieDto> aplatie() {
        List<CategorieDto> resultat = new ArrayList<>();
        branches.forEach(b -> {
            resultat.add(b.racine());
            resultat.addAll(b.sousCategories());
        });
        return resultat;
    }

    /** Nom d'une catégorie, {@code null} si aucune ne porte cet identifiant. */
    public String nom(Long id) {
        return aplatie().stream().filter(c -> c.id().equals(id)).map(CategorieDto::nom).findFirst().orElse(null);
    }

    /**
     * Choix proposés par un formulaire d'annonce : les catégories qui acceptent une nouvelle
     * annonce, plus la catégorie actuelle de l'annonce modifiée même si elle a été fermée
     * depuis (la conserver ne doit pas exiger d'en changer).
     */
    public ArbreCategories selectionnables(Long actuelle) {
        Predicate<CategorieDto> proposee = c -> c.selectionnable() || Objects.equals(c.id(), actuelle);
        List<Branche> filtrees = branches.stream()
                .map(b -> new Branche(b.racine(), proposee.test(b.racine()),
                        b.sousCategories().stream().filter(proposee).toList()))
                .filter(b -> b.racineProposee() || !b.sousCategories().isEmpty())
                .toList();
        return new ArbreCategories(filtrees, empreinte);
    }
}
