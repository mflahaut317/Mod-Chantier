package fr.maxence.evenements;

/** Dernier état reçu du serveur (côté joueur), lu par l'écran. */
public final class Recu {
    private Recu() {}

    public static volatile Paquets.Etat etat;
    public static volatile int version;
    public static volatile boolean ouvrir;
    public static volatile Paquets.Cartes cartes = new Paquets.Cartes(java.util.List.of(), java.util.List.of(), "", "");

    public static volatile Paquets.Victoire victoire;
    public static volatile boolean ouvrirVictoire;

    static void victoire(Paquets.Victoire v) {
        victoire = v;
        ouvrirVictoire = true;
    }

    public static volatile Paquets.Lg lg;
    public static volatile boolean ouvrirLg;

    static void lg(Paquets.Lg p) {
        lg = p;
        version++;
        if (p.ouvrir()) ouvrirLg = true;
    }

    static void cartes(Paquets.Cartes c) {
        cartes = c;
        version++;
    }

    static void etat(Paquets.Etat e) {
        etat = e;
        version++;
        if (e.ouvrirEcran()) ouvrir = true;
    }
}
