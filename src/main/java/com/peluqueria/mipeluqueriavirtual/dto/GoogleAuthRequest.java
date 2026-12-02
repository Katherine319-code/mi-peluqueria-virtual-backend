package com.peluqueria.mipeluqueriavirtual.dto;

// ─── GoogleAuthRequest ────────────────────────────────────────────────────
public class GoogleAuthRequest {
    private String token;
    private Boolean aceptaLegal;

    public String getToken() { return token; }
    public void setToken(String token) { this.token = token; }
    public Boolean getAceptaLegal() { return aceptaLegal; }
    public void setAceptaLegal(Boolean aceptaLegal) { this.aceptaLegal = aceptaLegal; }
}
