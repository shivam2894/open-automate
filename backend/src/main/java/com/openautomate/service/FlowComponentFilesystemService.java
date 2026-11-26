package com.openautomate.service;

import com.openautomate.model.flow.FlowComponent;
import org.springframework.stereotype.Service;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Persists project-scoped {@link FlowComponent} definitions as YAML under
 * {@code <project>/components/<componentId>.yaml}.
 */
@Service
public class FlowComponentFilesystemService {

    private final YAMLMapper yamlMapper;

    public FlowComponentFilesystemService() {
        this.yamlMapper = YAMLMapper.builder().build();
    }

    public Path getComponentsDirectory(Path projectPath) {
        return projectPath.resolve("components");
    }

    public Path getComponentFile(Path projectPath, String componentId) {
        if (componentId == null || componentId.isBlank() || componentId.contains("/") || componentId.contains("\\") || componentId.contains("..")) {
            throw new IllegalArgumentException("Invalid componentId: " + componentId);
        }
        return getComponentsDirectory(projectPath).resolve(componentId + ".yaml");
    }

    public void saveComponent(Path projectPath, FlowComponent component) {
        try {
            Path dir = getComponentsDirectory(projectPath);
            Files.createDirectories(dir);
            Path file = getComponentFile(projectPath, component.getId());
            yamlMapper.writeValue(file.toFile(), component);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to persist component '" + component.getId() + "'", ex);
        }
    }

    public Optional<FlowComponent> readComponent(Path projectPath, String componentId) {
        Path file = getComponentFile(projectPath, componentId);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(yamlMapper.readValue(file.toFile(), FlowComponent.class));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to read component '" + componentId + "'", ex);
        }
    }

    public List<FlowComponent> listAllComponents(Path projectPath) {
        Path dir = getComponentsDirectory(projectPath);
        if (!Files.exists(dir)) {
            return List.of();
        }
        List<FlowComponent> results = new ArrayList<>();
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".yaml"))
                    .forEach(p -> {
                        try {
                            results.add(yamlMapper.readValue(p.toFile(), FlowComponent.class));
                        } catch (Exception ex) {
                            throw new IllegalStateException("Failed to read component file: " + p.getFileName(), ex);
                        }
                    });
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to list components directory", ex);
        }
        results.sort(Comparator.comparing(c -> c.getName() != null ? c.getName().toLowerCase() : ""));
        return results;
    }

    public boolean deleteComponent(Path projectPath, String componentId) {
        try {
            return Files.deleteIfExists(getComponentFile(projectPath, componentId));
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to delete component '" + componentId + "'", ex);
        }
    }
}
