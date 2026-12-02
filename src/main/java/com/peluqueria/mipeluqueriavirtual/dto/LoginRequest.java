package com.peluqueria.mipeluqueriavirtual.dto;
 
// ─── LoginRequest ─────────────────────────────────────────────────────────────
public class LoginRequest {
    private String correo;
    private String password;
    private Boolean aceptaLegal;
 
    public String getCorreo() { return correo; }
    public void setCorreo(String correo) { this.correo = correo; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public Boolean getAceptaLegal() { return aceptaLegal; }
    public void setAceptaLegal(Boolean aceptaLegal) { this.aceptaLegal = aceptaLegal; }
    
}