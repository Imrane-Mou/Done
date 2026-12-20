package fr.isima.web.dons.securite;

import fr.isima.web.dons.domaine.Role;
import fr.isima.web.dons.domaine.Utilisateur;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Principal Spring Security : instantané immuable du compte, reconstruit à
 * chaque requête à partir du jeton (aucune session).
 */
public final class UtilisateurAuthentifie implements UserDetails, CredentialsContainer {

    private final Long id;
    private final String pseudo;
    private final int versionCompte;
    private final boolean actif;
    private final Set<GrantedAuthority> autorites;
    private String motDePasseHash;

    private UtilisateurAuthentifie(Long id, String pseudo, String motDePasseHash, int versionCompte, boolean actif,
                                   Set<GrantedAuthority> autorites) {
        this.id = id;
        this.pseudo = pseudo;
        this.motDePasseHash = motDePasseHash;
        this.versionCompte = versionCompte;
        this.actif = actif;
        this.autorites = autorites;
    }

    public static UtilisateurAuthentifie depuis(Utilisateur utilisateur) {
        Set<GrantedAuthority> autorites = utilisateur.getRoles().stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.name()))
                .collect(Collectors.toUnmodifiableSet());
        return new UtilisateurAuthentifie(utilisateur.getId(), utilisateur.getPseudo(),
                utilisateur.getMotDePasseHash(), utilisateur.getVersionCompte(), utilisateur.isActif(), autorites);
    }

    public Long getId() {
        return id;
    }

    public String getPseudo() {
        return pseudo;
    }

    public int getVersionCompte() {
        return versionCompte;
    }

    /** Rôle {@code ADMIN} : seulement pour adapter une représentation, les services revérifiant les droits en base. */
    public boolean estAdministrateur() {
        return autorites.contains(new SimpleGrantedAuthority("ROLE_" + Role.ADMIN.name()));
    }

    @Override
    public String getUsername() {
        return pseudo;
    }

    @Override
    public String getPassword() {
        return motDePasseHash;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return autorites;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    /**
     * Compte suspendu par la modération : la connexion est refusée (avec le même message
     * qu'un mot de passe erroné, pour ne rien révéler du compte) et ses jetons sont rejetés.
     */
    @Override
    public boolean isEnabled() {
        return actif;
    }

    /** L'empreinte n'est plus conservée une fois l'authentification réalisée. */
    @Override
    public void eraseCredentials() {
        this.motDePasseHash = null;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof UtilisateurAuthentifie u && Objects.equals(pseudo, u.pseudo);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(pseudo);
    }

    @Override
    public String toString() {
        return "UtilisateurAuthentifie[" + pseudo + "]";
    }
}
