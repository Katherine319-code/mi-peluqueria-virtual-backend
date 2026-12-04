package com.peluqueria.mipeluqueriavirtual.service;

import com.peluqueria.mipeluqueriavirtual.dto.AuthResponse;
import com.peluqueria.mipeluqueriavirtual.dto.LoginRequest;
import com.peluqueria.mipeluqueriavirtual.dto.RegisterRequest;
import com.peluqueria.mipeluqueriavirtual.entity.Rol;
import com.peluqueria.mipeluqueriavirtual.entity.Usuario;
import com.peluqueria.mipeluqueriavirtual.repository.UsuarioRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import com.peluqueria.mipeluqueriavirtual.service.EmailService;

import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AuthService {

    // NUEVO: version de los textos legales que la persona acepta
    private static final String VERSION_LEGAL = "2026-11";
    private static final String MSG_LEGAL =
            "Debes aceptar los terminos y condiciones, la politica de privacidad y las cookies";

    // Validaciones del registro (deben ser iguales a las del frontend, AuthScreen.tsx)
    // Nombres y apellidos: solo letras (con tildes y ñ), y espacio, apostrofe o guion entre palabras
    private static final Pattern PATRON_NOMBRE =
            Pattern.compile("^\\p{L}+(?:[ '\\-]\\p{L}+)*$");
    private static final Pattern PATRON_CORREO =
            Pattern.compile("^[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");
    // Celular colombiano: 10 digitos y empieza por 3
    private static final Pattern PATRON_CELULAR = Pattern.compile("^3\\d{9}$");

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private EmailService emailService;

    @Value("${google.client.id}")
    private String googleClientId;

    private final RestTemplate restTemplate = new RestTemplate();

    // NUEVO: guarda cuando y que version acepto la persona
    private void registrarAceptacion(Usuario usuario) {
        usuario.setFechaAceptacionLegal(LocalDateTime.now());
        usuario.setVersionLegal(VERSION_LEGAL);
    }

    // Regla de contraseña: entre 8 y 72 caracteres (BCrypt solo usa los primeros 72),
    // con al menos una letra y un numero. Se usa al registrarse y al restablecerla,
    // NO al iniciar sesion (para no bloquear a quien ya tenia una contraseña anterior).
    private void validarPassword(String password) {
        if (password == null || password.length() < 8) {
            throw new RuntimeException("La contraseña debe tener al menos 8 caracteres");
        }
        if (password.length() > 72) {
            throw new RuntimeException("La contraseña no puede tener más de 72 caracteres");
        }
        boolean tieneLetra = password.chars().anyMatch(Character::isLetter);
        boolean tieneNumero = password.chars().anyMatch(Character::isDigit);
        if (!tieneLetra || !tieneNumero) {
            throw new RuntimeException("La contraseña debe tener al menos una letra y un número");
        }
    }

    // ── Registro de cliente ───────────────────────────────────────────────────
    public AuthResponse registrar(RegisterRequest req) {
        // NUEVO: sin aceptacion no se crea la cuenta
        if (!Boolean.TRUE.equals(req.getAceptaLegal())) {
            throw new RuntimeException(MSG_LEGAL);
        }

        String nombre   = req.getNombre()   == null ? "" : req.getNombre().trim();
        String apellido = req.getApellido() == null ? "" : req.getApellido().trim();
        String correo   = req.getCorreo()   == null ? "" : req.getCorreo().trim();
        String telefono = req.getTelefono() == null ? "" : req.getTelefono().trim();

        if (nombre.isEmpty() || apellido.isEmpty() || correo.isEmpty() || telefono.isEmpty()) {
            throw new RuntimeException("Completa todos los campos");
        }
        if (!PATRON_NOMBRE.matcher(nombre).matches() || nombre.length() > 40) {
            throw new RuntimeException("Los nombres solo pueden tener letras");
        }
        if (!PATRON_NOMBRE.matcher(apellido).matches() || apellido.length() > 40) {
            throw new RuntimeException("Los apellidos solo pueden tener letras");
        }
        if (!PATRON_CELULAR.matcher(telefono).matches()) {
            throw new RuntimeException("El celular debe tener 10 dígitos y empezar por 3");
        }
        if (!PATRON_CORREO.matcher(correo).matches() || correo.length() > 100) {
            throw new RuntimeException("Ingresa un correo válido");
        }
        validarPassword(req.getPassword());

        if (usuarioRepository.existsByCorreo(correo)) {
            throw new RuntimeException("El correo ya está registrado");
        }
        Usuario usuario = new Usuario();
        usuario.setNombre(nombre);
        usuario.setApellido(apellido);
        usuario.setCorreo(correo);
        usuario.setPassword(passwordEncoder.encode(req.getPassword()));
        usuario.setTelefono(telefono);
        usuario.setRol(Rol.CLIENTE);
        registrarAceptacion(usuario); // NUEVO
        usuarioRepository.save(usuario);

        String token = jwtService.generarToken(usuario.getCorreo());
        return new AuthResponse(token, usuario.getId(), usuario.getCorreo(),
                usuario.getNombre(), usuario.getApellido(), usuario.getRol().name());
    }

    // ── Login ────────────────────────────────────────────────────────────────
    public AuthResponse login(LoginRequest req) {
        Usuario usuario = usuarioRepository.findByCorreo(req.getCorreo())
                .orElseThrow(() -> new RuntimeException("Usuario no encontrado"));

        if (!passwordEncoder.matches(req.getPassword(), usuario.getPassword())) {
            throw new RuntimeException("Contraseña incorrecta");
        }
        if (!usuario.getActivo()) {
            throw new RuntimeException("Usuario inactivo");
        }

        // NUEVO: cuentas anteriores sin registro de aceptacion la guardan al iniciar sesion
        if (Boolean.TRUE.equals(req.getAceptaLegal()) && usuario.getFechaAceptacionLegal() == null) {
            registrarAceptacion(usuario);
            usuarioRepository.save(usuario);
        }

        String token = jwtService.generarToken(usuario.getCorreo());
        return new AuthResponse(token, usuario.getId(), usuario.getCorreo(),
                usuario.getNombre(), usuario.getApellido(), usuario.getRol().name());
    }

    // ── Login / registro con Google ───────────────────────────────────────────
    @SuppressWarnings("unchecked")
    public AuthResponse loginConGoogle(String idToken, Boolean aceptaLegal) { // NUEVO: parametro
        // Verifica el token directamente con el endpoint publico de Google
        String url = "https://oauth2.googleapis.com/tokeninfo?id_token=" + idToken;
        Map<String, Object> datos;
        try {
            datos = restTemplate.getForObject(url, Map.class);
        } catch (Exception e) {
            throw new RuntimeException("Token de Google invalido o expirado");
        }

        if (datos == null || !googleClientId.equals(datos.get("aud"))) {
            throw new RuntimeException("Token de Google no corresponde a esta aplicacion");
        }

        Boolean emailVerified = Boolean.valueOf(String.valueOf(datos.get("email_verified")));
        if (!Boolean.TRUE.equals(emailVerified)) {
            throw new RuntimeException("El correo de Google no esta verificado");
        }

        String correo   = String.valueOf(datos.get("email"));
        String nombre   = String.valueOf(datos.getOrDefault("given_name", "Usuario"));
        String apellido = String.valueOf(datos.getOrDefault("family_name", ""));

        // NUEVO: si la cuenta no existe, solo se crea con aceptacion
        Usuario usuario = usuarioRepository.findByCorreo(correo).orElse(null);
        if (usuario == null) {
            if (!Boolean.TRUE.equals(aceptaLegal)) {
                throw new RuntimeException(MSG_LEGAL);
            }
            Usuario nuevo = new Usuario();
            nuevo.setNombre(nombre);
            nuevo.setApellido(apellido);
            nuevo.setCorreo(correo);
            // password aleatoria: nunca se usara para iniciar sesion con este metodo
            nuevo.setPassword(passwordEncoder.encode(UUID.randomUUID().toString()));
            nuevo.setRol(Rol.CLIENTE);
            nuevo.setActivo(true);
            nuevo.setProveedorAuth("GOOGLE");
            registrarAceptacion(nuevo);
            usuario = usuarioRepository.save(nuevo);
        } else if (Boolean.TRUE.equals(aceptaLegal) && usuario.getFechaAceptacionLegal() == null) {
            // cuenta anterior sin registro de aceptacion
            registrarAceptacion(usuario);
            usuario = usuarioRepository.save(usuario);
        }

        if (!usuario.getActivo()) {
            throw new RuntimeException("Usuario inactivo");
        }

        String token = jwtService.generarToken(usuario.getCorreo());
        return new AuthResponse(token, usuario.getId(), usuario.getCorreo(),
                usuario.getNombre(), usuario.getApellido(), usuario.getRol().name());
    }

    private final SecureRandom random = new SecureRandom();

    public void solicitarRecuperacion(String correo) {
        Usuario usuario = usuarioRepository.findByCorreo(correo)
                .orElseThrow(() -> new RuntimeException("No existe una cuenta con ese correo"));

        if (usuario.getRol() != Rol.CLIENTE) {
            throw new RuntimeException("La recuperacion de contrasena solo esta disponible para clientes");
        }

        String codigo = String.format("%06d", random.nextInt(1_000_000));
        usuario.setResetCodigo(codigo);
        usuario.setResetExpiracion(LocalDateTime.now().plusMinutes(15));
        usuarioRepository.save(usuario);

        emailService.enviarCodigoRecuperacion(usuario.getCorreo(), usuario.getNombre(), codigo);
    }

    public void restablecerPassword(String correo, String codigo, String nuevaPassword) {
        Usuario usuario = usuarioRepository.findByCorreo(correo)
                .orElseThrow(() -> new RuntimeException("No existe una cuenta con ese correo"));

        if (usuario.getResetCodigo() == null || !usuario.getResetCodigo().equals(codigo)) {
            throw new RuntimeException("Codigo invalido");
        }
        if (usuario.getResetExpiracion() == null || usuario.getResetExpiracion().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("El codigo ha expirado, solicita uno nuevo");
        }

        validarPassword(nuevaPassword);

        usuario.setPassword(passwordEncoder.encode(nuevaPassword));
        usuario.setResetCodigo(null);
        usuario.setResetExpiracion(null);
        usuarioRepository.save(usuario);
    }

}