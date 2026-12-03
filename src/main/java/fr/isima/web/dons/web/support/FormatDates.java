package fr.isima.web.dons.web.support;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Affichage des dates dans les gabarits ({@code ${@dates.jour(instant)}}) : tout
 * est stocké en UTC, seul l'affichage est converti dans le fuseau des utilisateurs.
 */
@Component("dates")
public class FormatDates {

    private static final ZoneId FUSEAU = ZoneId.of("Europe/Paris");
    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH);
    private static final DateTimeFormatter JOUR_HEURE =
            DateTimeFormatter.ofPattern("d MMMM yyyy 'à' HH'h'mm", Locale.FRENCH);

    public String jour(Instant instant) {
        return instant == null ? "" : JOUR.format(instant.atZone(FUSEAU));
    }

    public String jourHeure(Instant instant) {
        return instant == null ? "" : JOUR_HEURE.format(instant.atZone(FUSEAU));
    }
}
