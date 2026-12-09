
# Rosenweg-Abschnitt der Einstellungen (Commons RosenwegEinstellungen): Stand per Name aus dem
# Manifest (ch.rosenweg4303.einstellung.stand), auch wenn die App CloudStatus sonst nicht nutzt.
-keep class ch.rosenweg4303.cloud.CloudStatus {
    public static java.lang.String stand(android.content.Context);
}
