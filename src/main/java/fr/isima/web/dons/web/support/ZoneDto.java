package fr.isima.web.dons.web.support;

import fr.isima.web.dons.domaine.Zone;

/** Représentation d'une zone géographique. */
public record ZoneDto(String codePostal, String ville, String departement) {

    public static ZoneDto de(Zone zone) {
        return zone == null ? null : new ZoneDto(zone.getCodePostal(), zone.getVille(), zone.getDepartement());
    }
}
