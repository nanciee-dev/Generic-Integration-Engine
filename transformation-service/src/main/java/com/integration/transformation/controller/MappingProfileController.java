package com.integration.transformation.controller;

import com.integration.transformation.model.MappingProfile;
import com.integration.transformation.repository.MappingProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/mapping-profiles")
@RequiredArgsConstructor
@CrossOrigin(origins = "*") // tighten in production; open for local dashboard dev
public class MappingProfileController {

    private final MappingProfileRepository repository;

    @GetMapping
    public List<MappingProfile> listAll() {
        return repository.findAll();
    }

    @GetMapping("/{name}")
    public ResponseEntity<MappingProfile> get(@PathVariable String name) {
        return repository.findById(name).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    public MappingProfile create(@RequestBody MappingProfile profile) {
        return repository.save(profile);
    }

    @PutMapping("/{name}")
    public ResponseEntity<MappingProfile> update(@PathVariable String name, @RequestBody MappingProfile profile) {
        if (!repository.existsById(name)) return ResponseEntity.notFound().build();
        profile.setProfileName(name);
        return ResponseEntity.ok(repository.save(profile));
    }

    @DeleteMapping("/{name}")
    public ResponseEntity<Void> delete(@PathVariable String name) {
        repository.deleteById(name);
        return ResponseEntity.noContent().build();
    }
}
