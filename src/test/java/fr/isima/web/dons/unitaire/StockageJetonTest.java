package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;

import fr.isima.web.dons.client.Jeton;
import fr.isima.web.dons.client.StockageJeton;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Conservation du jeton entre deux exécutions de la ligne de commande. */
class StockageJetonTest {

    private static final Instant MAINTENANT = Instant.parse("2026-12-03T15:00:00Z");

    @TempDir
    Path dossier;

    private Path fichier;
    private StockageJeton stockage;

    @BeforeEach
    void preparer() {
        fichier = dossier.resolve("sous-dossier").resolve("jeton");
        stockage = new StockageJeton(fichier, Clock.fixed(MAINTENANT, ZoneOffset.UTC));
    }

    @Test
    void enregistrerPuisCharger_retrouveLeMemeJeton() {
        Jeton jeton = new Jeton("abc.def", MAINTENANT.plusSeconds(3600));

        stockage.enregistrer(jeton);

        assertThat(stockage.charger()).contains(jeton);
    }

    @Test
    void enregistrer_creeLesDossiersManquants() {
        stockage.enregistrer(new Jeton("abc.def", MAINTENANT.plusSeconds(60)));

        assertThat(fichier).exists();
    }

    @Test
    void fichierAbsent_aucunJeton() {
        assertThat(stockage.charger()).isEmpty();
    }

    @Test
    void jetonExpire_ignore() {
        stockage.enregistrer(new Jeton("abc.def", MAINTENANT.minusSeconds(1)));

        assertThat(stockage.charger()).isEmpty();
    }

    @Test
    void fichierIllisible_aucunJetonEtPasDException() throws IOException {
        Files.createDirectories(fichier.getParent());
        Files.writeString(fichier, "n'importe quoi\nde pas valide");

        assertThat(stockage.charger()).isEmpty();
    }

    @Test
    void effacer_supprimeLeFichierEtTolereSonAbsence() {
        stockage.enregistrer(new Jeton("abc.def", MAINTENANT.plusSeconds(60)));

        stockage.effacer();
        stockage.effacer();

        assertThat(fichier).doesNotExist();
        assertThat(stockage.charger()).isEmpty();
    }
}
