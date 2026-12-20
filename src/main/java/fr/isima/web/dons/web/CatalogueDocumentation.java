package fr.isima.web.dons.web;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Photo;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Documentation des relations de liens (cible du CURIE {@code dons}) et des types
 * d'erreur ({@code type} des problèmes RFC 9457). Un client découvre ici ce qu'il
 * peut faire en suivant une relation, sans documentation externe.
 */
public final class CatalogueDocumentation {

    /** Entrée de documentation. */
    public record Entree(String nom, String titre, String description, String methodes) {
    }

    public static final Map<String, Entree> RELATIONS = new LinkedHashMap<>();
    public static final Map<String, Entree> ERREURS = new LinkedHashMap<>();

    private static void relation(String nom, String titre, String methodes, String description) {
        RELATIONS.put(nom, new Entree(nom, titre, description, methodes));
    }

    private static void erreur(String code, String titre, String statut, String description) {
        ERREURS.put(code, new Entree(code, titre, description, statut));
    }

    static {
        relation("annonces", "Collection des annonces", "GET, POST",
                "Recherche paginée et filtrée (texte, categorie, codePostal, departement, etats, modeRemise, motsCles, "
                + "uniquementEnLot, donneur, page, size, tri). POST crée une annonce (authentification requise). "
                + "Une catégorie principale inclut ses sous-catégories.");
        relation("categories", "Catégories", "GET, POST",
                "Hiérarchie des catégories sur deux niveaux, chaque catégorie principale suivie de ses "
                + "sous-catégories (parentId). POST en crée une (administrateurs).");
        relation("categorie", "Catégorie", "GET, PUT",
                "Catégorie de l'annonce, ou catégorie elle-même. PUT la remplace (administrateurs, conditionnel) ; "
                + "une catégorie fermée (active: false) n'accueille plus de nouvelle annonce.");
        relation("parent", "Catégorie parente", "GET", "Catégorie principale dont la catégorie est une sous-catégorie.");
        relation("recherche", "Gabarit de recherche", "GET",
                "Gabarit d'URI (RFC 6570) des paramètres de recherche de la collection des annonces.");
        relation("donneur", "Profil du donneur", "GET", "Profil public de la personne qui donne l'objet.");
        relation("mots-cles", "Mots-clés", "GET, PUT",
                "Sur une annonce : ses mots-clés (PUT remplace l'ensemble, conditionnel). À la racine : autocomplétion "
                + "(?q=, ?limite=).");
        relation("photo", "Photo de l'objet", "GET, DELETE",
                "Image de l'annonce (type de média dans « type »), la principale en premier. Immuable : mise en cache "
                + "longue (immutable). DELETE la retire (donneur, idempotent, 204).");
        relation("photos", "Photos d'une annonce", "GET, POST",
                "Métadonnées des photos (" + Annonce.MAX_PHOTOS + " au plus). POST ajoute une photo : corps brut "
                + "image/jpeg, image/png ou image/webp de " + Photo.TAILLE_MAX / (1024 * 1024) + " Mo et de "
                + Photo.PIXELS_MAX / 1_000_000 + " millions de pixels au plus (201 + Location ; 422 au-delà). "
                + "If-Match facultatif.");
        relation("zones", "Zones utilisées", "GET", "Départements, codes postaux et villes où des annonces sont proposées.");
        relation("favori", "Favori de l'appelant", "GET, PUT, DELETE",
                "État de mise en favori de l'annonce : PUT l'ajoute, DELETE la retire (idempotents, 204).");
        relation("conversations", "Conversations", "GET, POST",
                "Conversations de l'appelant ; POST ouvre une conversation sur une annonce ou un lot (303 si elle existe déjà).");
        relation("messages", "Messages d'une conversation", "GET, POST",
                "Fil paginé des messages ; POST envoie un message (le destinataire est notifié).");
        relation("conversation", "Conversation", "GET", "Conversation à laquelle appartient la ressource.");
        relation("annonce", "Annonce", "GET", "Annonce à laquelle se rapporte la ressource.");
        relation("lots", "Collection des lots", "GET, POST",
                "Lots d'objets d'un même donneur, cédés ensemble. POST crée un lot.");
        relation("lot", "Lot", "GET", "Lot dont fait partie l'annonce, ou sujet de la conversation.");
        relation("inscription", "Inscription", "POST", "Création d'un compte (201 + Location du profil).");
        relation("jetons", "Jetons d'authentification", "POST, DELETE",
                "POST échange pseudo et mot de passe contre un jeton signé (corps JSON et cookie) ; DELETE expire le cookie.");
        relation("moi", "Espace personnel", "GET, PATCH",
                "Alias de l'utilisateur courant (lien canonical vers son profil) ; PATCH modifie le profil (conditionnel).");
        relation("mes-annonces", "Mes annonces", "GET", "Annonces de l'appelant, brouillons compris.");
        relation("mes-lots", "Mes lots", "GET", "Lots de l'appelant.");
        relation("mes-favoris", "Mes favoris", "GET", "Annonces mises en favori par l'appelant.");
        relation("mes-recherches", "Mes recherches", "GET, POST",
                "Recherches sauvegardées ; POST en enregistre une. Les nouvelles annonces correspondantes sont notifiées.");
        relation("resultats", "Résultats d'une recherche", "GET",
                "303 See Other vers la collection des annonces filtrée par les critères de la recherche.");
        relation("mes-notifications", "Mes notifications", "GET, DELETE",
                "Notifications de l'appelant (?lue=false) ; DELETE vide la liste.");
        relation("mes-conversations", "Mes conversations", "GET", "Conversations de l'appelant.");
        relation("mes-blocages", "Membres bloqués", "GET", "Membres que l'appelant a bloqués.");
        relation("blocage", "Blocage d'un membre", "GET, PUT, DELETE",
                "Gabarit /moi/blocages/{pseudo} : PUT bloque le membre, DELETE le débloque (idempotents, 204). "
                + "Tant que l'un des deux a bloqué l'autre, aucune nouvelle conversation ni aucun nouveau message "
                + "entre eux (403) ; l'historique reste lisible.");
        relation("utilisateur", "Membre", "GET", "Profil public du membre concerné.");
        relation("signalements", "Signalements", "GET, POST",
                "Sur une annonce : POST la signale (motif, description ; 201, 409 si un signalement de "
                + "l'appelant y est déjà en attente). À la racine : file de modération des administrateurs "
                + "(?statut=EN_ATTENTE|RETENU|REJETE).");
        relation("signalement-membre", "Signaler un membre", "POST",
                "Gabarit /utilisateurs/{pseudo}/signalements : POST signale le membre (mêmes règles).");
        relation("signalement", "Signalement", "GET, PATCH",
                "Visible de son auteur et des administrateurs. PATCH {\"statut\": \"RETENU\" | \"REJETE\"} "
                + "(administrateurs, conditionnel) : décision définitive ; retenu, il retire l'annonce ou suspend "
                + "le compte signalé.");
        relation("auteur", "Auteur", "GET", "Membre à l'origine de la ressource.");
        relation("destinataire", "Destinataire", "GET", "Membre visé par la ressource (membre évalué par un avis).");
        relation("avis", "Avis", "GET, POST",
                "Sur une annonce donnée : avis du don (deux au plus) ; POST {\"note\": 1 à 5, \"commentaire\"} "
                + "évalue l'autre partie (donneur ou bénéficiaire seulement, une fois chacun : 201, 409 au second "
                + "avis, 422 si le don n'a pas eu lieu). Sur un profil : avis reçus par le membre, les plus récents "
                + "d'abord. Un avis est public et définitif.");

        erreur("introuvable", "Ressource introuvable", "404",
                "La ressource n'existe pas, ou n'est pas visible pour vous (brouillon, recherche ou "
                + "conversation d'autrui).");
        erreur("validation", "Requête invalide", "400",
                "Paramètres ou corps invalides ; la propriété « erreurs » détaille chaque champ.");
        erreur("regle-metier", "Règle métier non respectée", "422",
                "La requête est bien formée mais enfreint une règle (annonce d'un autre donneur dans un lot…).");
        erreur("transition-interdite", "Changement de statut impossible", "409",
                "Le cycle de vie n'autorise pas ce changement ; « depuis » et « vers » précisent les statuts.");
        erreur("conflit-concurrent", "Modification concurrente", "409",
                "Une autre requête a modifié la ressource au même moment : relisez-la puis réessayez.");
        erreur("precondition-requise", "Précondition requise", "428",
                "L'écriture doit être conditionnelle : lisez la ressource (GET) et renvoyez son ETag dans If-Match.");
        erreur("precondition-echouee", "Version périmée", "412",
                "L'ETag présenté dans If-Match ne correspond plus à la version courante : relisez la ressource.");
        erreur("doublon", "Valeur déjà utilisée", "409",
                "La valeur doit être unique (pseudo, adresse, nom de recherche…) ; « champ » indique laquelle.");
        erreur("acces-refuse", "Accès refusé", "403",
                "Action réservée au propriétaire de la ressource.");
        erreur("authentification-requise", "Authentification requise", "401",
                "Obtenez un jeton par POST /jetons puis envoyez-le dans l'en-tête Authorization: Bearer.");
        erreur("identifiants-invalides", "Identifiants invalides", "401", "Pseudo ou mot de passe incorrect.");
        erreur("trop-de-tentatives", "Trop de tentatives de connexion", "429",
                "Trop d'échecs de connexion pour ce pseudo depuis cette adresse ; réessayez après le délai "
                + "indiqué par l'en-tête Retry-After.");
        erreur("representation-indisponible", "Représentation indisponible", "406",
                "Aucune représentation ne correspond à l'en-tête Accept (HTML, HAL, HAL-FORMS ou JSON).");
        erreur("methode-non-autorisee", "Méthode non autorisée", "405",
                "Cette méthode HTTP ne s'applique pas à la ressource ; l'en-tête Allow liste les méthodes possibles.");
        erreur("type-non-supporte", "Type de contenu non pris en charge", "415",
                "Envoyez du JSON (application/json) ou un formulaire (application/x-www-form-urlencoded) ; "
                + "une photo, en image/jpeg, image/png ou image/webp.");
        erreur("photo-invalide", "Photo non reconnue", "415",
                "Le contenu n'est pas une image JPEG, PNG ou WebP : le format est vérifié sur les octets eux-mêmes "
                + "(signature, puis en-tête complet et cohérent), pas sur le type déclaré.");
        erreur("trop-volumineux", "Contenu trop volumineux", "413",
                "Une photo pèse au plus " + Photo.TAILLE_MAX / (1024 * 1024) + " Mo.");
    }

    private CatalogueDocumentation() {
    }
}
