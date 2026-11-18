package com.example.inversor_app.service;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.POST;

public interface InversorApi {

    @GET("/")
    Call<String> ler();

    @POST("/")
    Call<Void> escrever(@Body String dados);
}