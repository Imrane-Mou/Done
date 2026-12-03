package fr.isima.web.dons.client;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Conserve le jeton dans un fichier (deux lignes : valeur, expiration) pour que les
 * commandes suivantes restent connectées. Un jeton expiré ou un fichier illisible
 * sont traités comme une absence de jeton.
 */
public class StockageJeton {

    private final Path fichier;
    private final Clock horloge;

    public StockageJeton(Path fichier, Clock horloge) {
        this.fichier = fichier;
        this.horloge = horloge;
    }

    public void enregistrer(Jeton jeton) {
        try {
            Files.createDirectories(fichier.getParent());
            Files.write(fichier, List.of(jeton.valeur(), jeton.expireLe().toString()), StandardCharsets.UTF_8);
            reserverAuProprietaire();
        } catch (IOException e) {
            throw new UncheckedIOException("Impossible d'enregistrer le jeton dans " + fichier, e);
        }
    }

    public Optional<Jeton> charger() {
        try {
            List<String> lignes = Files.readAllLines(fichier, StandardCharsets.UTF_8);
            Jeton jeton = new Jeton(lignes.get(0).strip(), Instant.parse(lignes.get(1).strip()));
            return jeton.valeur().isEmpty() || !jeton.expireLe().isAfter(Instant.now(horloge))
                    ? Optional.empty() : Optional.of(jeton);
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    public void effacer() {
        try {
            Files.deleteIfExists(fichier);
        } catch (IOException e) {
            throw new UncheckedIOException("Impossible de supprimer " + fichier, e);
        }
    }

    /** Le jeton vaut mot de passe : lecture réservée au propriétaire quand le système de fichiers le permet. */
    private void reserverAuProprietaire() {
        try {
            Files.setPosixFilePermissions(fichier, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException e) {
            // système de fichiers sans permissions POSIX (Windows) : rien à faire
        }
    }
}
