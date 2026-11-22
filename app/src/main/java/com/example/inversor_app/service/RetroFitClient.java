package com.example.inversor_app.service;

import retrofit2.Retrofit;
import retrofit2.converter.scalars.ScalarsConverterFactory;

public class RetroFitClient {
    private static String baseUrl = "http://10.0.2.2:8080";
    private static Retrofit retrofit = null;

    public static InversorApi getInversorApi() {
        if (retrofit == null) {
            retrofit = new Retrofit.Builder()
                    .baseUrl(baseUrl)
                    .addConverterFactory(ScalarsConverterFactory.create())
                    .build();
        }
        return retrofit.create(InversorApi.class);
    }

    public static String getBaseUrl() {
        return baseUrl;
    }

    public static void setBaseUrl(String novaUrl) {
        String url = novaUrl.trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "http://" + url;
        }
        if (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        baseUrl = url;
        retrofit = null;
    }
}
