
# Rosenweg-Abschnitt der Einstellungen (Commons RosenwegEinstellungen): Stand per Name aus dem
# Manifest (ch.rosenweg4303.einstellung.stand), auch wenn die App CloudStatus sonst nicht nutzt.
-keep class ch.rosenweg4303.cloud.CloudStatus {
    public static java.lang.String stand(android.content.Context);
}

# Rosenweg Updater ist optional (Play-Builds lassen ihn weg): cloud ruft ihn per Name auf (Updater.kt).
# Ist er in der App, muss jetztPruefen ueber R8 hinweg mit diesem Namen bleiben; fehlt er, keine Warnung.
-keep class ch.rosenweg4303.updater.RosenwegUpdater {
    public static void jetztPruefen(android.content.Context);
}
-dontwarn ch.rosenweg4303.updater.**
