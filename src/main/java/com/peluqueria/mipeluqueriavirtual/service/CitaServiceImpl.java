package com.peluqueria.mipeluqueriavirtual.service;

import com.peluqueria.mipeluqueriavirtual.entity.Cita;
import com.peluqueria.mipeluqueriavirtual.repository.CitaRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Optional;

@Service
public class CitaServiceImpl implements CitaService {

    @Autowired
    private CitaRepository citaRepository;

    // Buscar por ID
    @Override
    public Optional<Cita> findById(int id) {
        return citaRepository.findById((long) id);
    }

    // Listar todas
    @Override
    public List<Cita> findAll() {
        return citaRepository.findAll();
    }

    // Crear
    @Override
    public Cita save(Cita cita) {
        // Validar que el estilista no tenga otra cita a esa fecha y hora
        if (citaRepository.existsByEstilistaIdAndFechaAndHoraAndEstadoNot(
                cita.getEstilista().getId(),
                cita.getFecha(),
                cita.getHora(),
                Cita.EstadoCita.CANCELADA)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ese estilista ya tiene una cita a esa hora");
        }

        cita.setEstado(Cita.EstadoCita.CONFIRMADA);
        return citaRepository.save(cita);
    }

    // Eliminar
    @Override
    public void deleteById(int id) {
        citaRepository.deleteById((long) id);
    }

    // Actualizar
    @Override
    public Cita actualizar(int id, Cita citaNueva) {
        Cita citaEnBD = citaRepository.findById((long) id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "La cita no existe"));

        // Si no se está cancelando, validar que el nuevo horario esté libre
        // (ignorando la propia cita para que no choque consigo misma)
        if (citaNueva.getEstado() != Cita.EstadoCita.CANCELADA
                && citaRepository.existsByEstilistaIdAndFechaAndHoraAndEstadoNotAndIdNot(
                        citaNueva.getEstilista().getId(),
                        citaNueva.getFecha(),
                        citaNueva.getHora(),
                        Cita.EstadoCita.CANCELADA,
                        (long) id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ese estilista ya tiene una cita a esa hora");
        }

        citaEnBD.setServicio(citaNueva.getServicio());
        citaEnBD.setEstilista(citaNueva.getEstilista());
        citaEnBD.setCliente(citaNueva.getCliente());
        citaEnBD.setFecha(citaNueva.getFecha());
        citaEnBD.setHora(citaNueva.getHora());
        citaEnBD.setTotal(citaNueva.getTotal());
        citaEnBD.setPagada(citaNueva.getPagada());
        citaEnBD.setNotas(citaNueva.getNotas());
        citaEnBD.setEstado(citaNueva.getEstado());

        return citaRepository.save(citaEnBD);
    }
}
