package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Hiérarchie des catégories (deux niveaux, sans cycle) et classement des annonces. */
class CategorieTest {

    private static Categorie avecId(Categorie categorie, long id) {
        ReflectionTestUtils.setField(categorie, "id", id);
        return categorie;
    }

    @Test
    void creation_racineEtSousCategorie() {
        Categorie maison = avecId(new Categorie(" Maison ", " Équipement de la maison ", null), 1);
        Categorie meubles = avecId(new Categorie("Meubles", "  ", maison), 2);

        assertThat(maison.getNom()).isEqualTo("Maison");
        assertThat(maison.getDescription()).isEqualTo("Équipement de la maison");
        assertThat(maison.estRacine()).isTrue();
        assertThat(maison.getSousCategories()).containsExactly(meubles);
        assertThat(meubles.getParent()).isEqualTo(maison);
        assertThat(meubles.getDescription()).isNull();
        assertThat(meubles.estRacine()).isFalse();
    }

    @Test
    void sousCategorieDUneSousCategorie_refusee() {
        Categorie maison = avecId(new Categorie("Maison", null, null), 1);
        Categorie meubles = avecId(new Categorie("Meubles", null, maison), 2);

        assertThatThrownBy(() -> new Categorie("Chaises", null, meubles))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("deux niveaux");
    }

    @Test
    void propreParente_refusee() {
        Categorie maison = avecId(new Categorie("Maison", null, null), 1);

        assertThatThrownBy(() -> maison.rattacherA(maison)).isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("sa propre catégorie parente");
        // Même identifiant, autre instance (entité relue) : même refus.
        assertThatThrownBy(() -> maison.rattacherA(avecId(new Categorie("Maison", null, null), 1)))
                .isInstanceOf(RegleMetierException.class);
    }

    /** A → B puis B → A : le second rattachement créerait un cycle, il est refusé. */
    @Test
    void cycle_refuse() {
        Categorie a = avecId(new Categorie("A", null, null), 1);
        Categorie b = avecId(new Categorie("B", null, null), 2);
        a.rattacherA(b);

        assertThatThrownBy(() -> b.rattacherA(a)).isInstanceOf(RegleMetierException.class);
        assertThat(b.getParent()).isNull();
        assertThat(a.getParent()).isEqualTo(b);
    }

    @Test
    void categorieAvecSousCategories_resteRacine() {
        Categorie maison = avecId(new Categorie("Maison", null, null), 1);
        avecId(new Categorie("Meubles", null, maison), 2);
        Categorie loisirs = avecId(new Categorie("Loisirs", null, null), 3);

        assertThatThrownBy(() -> maison.rattacherA(loisirs))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("a des sous-catégories");
    }

    @Test
    void deplacement_dUnParentALAutre_puisALaRacine() {
        Categorie maison = avecId(new Categorie("Maison", null, null), 1);
        Categorie loisirs = avecId(new Categorie("Loisirs", null, null), 2);
        Categorie velos = avecId(new Categorie("Vélos", null, maison), 3);

        velos.rattacherA(loisirs);
        assertThat(velos.getParent()).isEqualTo(loisirs);
        assertThat(maison.getSousCategories()).isEmpty();
        assertThat(loisirs.getSousCategories()).containsExactly(velos);

        velos.rattacherA(loisirs);
        assertThat(loisirs.getSousCategories()).containsExactly(velos);

        velos.rattacherA(null);
        assertThat(velos.estRacine()).isTrue();
        assertThat(loisirs.getSousCategories()).isEmpty();
    }

    @Test
    void selectionnable_siActiveEtParenteActive() {
        Categorie maison = avecId(new Categorie("Maison", null, null), 1);
        Categorie meubles = avecId(new Categorie("Meubles", null, maison), 2);
        assertThat(meubles.estSelectionnable()).isTrue();

        maison.activer(false);
        assertThat(maison.estSelectionnable()).isFalse();
        assertThat(meubles.estSelectionnable()).isFalse();

        maison.activer(true);
        meubles.activer(false);
        assertThat(meubles.estSelectionnable()).isFalse();
        assertThat(maison.estSelectionnable()).isTrue();
    }

    @Test
    void annonce_classeeDansUneCategorie_inactiveRefusee_saufSiDejaClassee() {
        Categorie divers = avecId(new Categorie("Divers", null, null), 1);
        Categorie meubles = avecId(new Categorie("Meubles", null, null), 2);
        Utilisateur marie = new Utilisateur("marie", "marie@exemple.fr", "hash", "Marie");
        Annonce annonce = new Annonce(marie, "Table basse", "Table basse en chêne massif", Etat.BON_ETAT,
                new Zone("63000", "Clermont-Ferrand"), ModeRemise.MAIN_PROPRE, divers);
        assertThat(annonce.getCategorie()).isEqualTo(divers);

        annonce.classerDans(meubles);
        assertThat(annonce.getCategorie()).isEqualTo(meubles);

        meubles.activer(false);
        annonce.classerDans(meubles);
        assertThat(annonce.getCategorie()).isEqualTo(meubles);

        annonce.classerDans(divers);
        assertThatThrownBy(() -> annonce.classerDans(meubles))
                .isInstanceOf(RegleMetierException.class)
                .hasMessageContaining("« Meubles » n'accueille plus d'annonce");
        assertThat(annonce.getCategorie()).isEqualTo(divers);
    }
}
