package com.example.inversor_app.model;

public class EstadoInversor {

    private String display = "";
    private String leds = "0000000";
    private String teclas = "00000000";
    private int potenciometro = 0;
    private String entradasDigitais = "0000";
    private String saidaDigital = "0";
    private int saidaAnalogica = 0;
    private int entradaAnalogica = 0;

    // Converte o texto do GET: {DISPLAY;LEDS;TECLAS;POT;DI;DO;AO;AI}
    public static EstadoInversor fromTexto(String texto) {
        String limpo = texto.trim().replace("{", "").replace("}", "");
        String[] v = limpo.split(";", -1); // -1 mantém campos vazios (ex.: display vazio)

        if (v.length < 8) {
            throw new IllegalArgumentException("Esperava 8 campos, veio " + v.length + ": " + texto);
        }

        EstadoInversor e = new EstadoInversor();
        e.display = v[0];
        e.leds = v[1].trim();
        e.teclas = v[2].trim();
        e.potenciometro = paraInt(v[3]);
        e.entradasDigitais = v[4].trim();
        e.saidaDigital = v[5].trim();
        e.saidaAnalogica = paraInt(v[6]);
        e.entradaAnalogica = paraInt(v[7]);
        return e;
    }

    private static int paraInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    public String getDisplay() {
        return display;
    }

    public String getLeds() {
        return leds;
    }

    public String getTeclas() {
        return teclas;
    }

    public int getPotenciometro() {
        return potenciometro;
    }

    public String getEntradasDigitais() {
        return entradasDigitais;
    }

    public String getSaidaDigital() {
        return saidaDigital;
    }

    public int getSaidaAnalogica() {
        return saidaAnalogica;
    }

    public int getEntradaAnalogica() {
        return entradaAnalogica;
    }
}
