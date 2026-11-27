package fr.isima.web.dons.service;

import java.util.Set;

/**
 * Précondition d'une écriture conditionnelle ({@code If-Match}), traduite par la
 * couche web en versions JPA acceptables. Elle est vérifiée par le service dans
 * la transaction même de l'écriture : pas de fenêtre entre contrôle et écriture.
 *
 * @param versions   versions acceptées (issues des ETag présentés)
 * @param quelconque {@code If-Match: *} — la ressource doit seulement exister
 */
public record VersionAttendue(Set<Long> versions, boolean quelconque) {

    public static final VersionAttendue QUELCONQUE = new VersionAttendue(Set.of(), true);

    public static VersionAttendue parmi(Set<Long> versions) {
        return new VersionAttendue(Set.copyOf(versions), false);
    }

    /** @throws VersionPerimeeException si la version courante ne correspond à aucun ETag présenté */
    public void verifier(Long versionCourante) {
        if (!quelconque && !versions.contains(versionCourante)) {
            throw new VersionPerimeeException();
        }
    }
}
