package com.openautomate.service;

import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.Project;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestCaseValidationResult;
import com.openautomate.model.TestObject;
import com.openautomate.model.ValidationIssue;
import com.openautomate.model.flow.CallComponentNode;
import com.openautomate.model.flow.ComponentParameterDefinition;
import com.openautomate.model.flow.FlowComponent;
import com.openautomate.model.flow.TestNode;
import com.openautomate.model.flow.TestNodeTreeWalker;
import com.openautomate.service.execution.flow.ComponentResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Manages project-scoped reusable {@link FlowComponent} definitions, cycle detection,
 * object-reference protection, and transitive Grid bundling.
 */
@Service
public class FlowComponentService implements ComponentResolver {

    private final ProjectRegistryService registryService;
    private final FlowComponentFilesystemService componentFilesystemService;
    private final TestCaseFilesystemService testCaseFilesystemService;
    private final ObjectRepositoryFilesystemService objectFilesystemService;
    private final TestCaseValidationService validationService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;

    @Autowired
    public FlowComponentService(
            ProjectRegistryService registryService,
            FlowComponentFilesystemService componentFilesystemService,
            TestCaseFilesystemService testCaseFilesystemService,
            ObjectRepositoryFilesystemService objectFilesystemService,
            TestCaseValidationService validationService,
            com.openautomate.service.auth.ProjectSecurityService securityService
    ) {
        this.registryService = registryService;
        this.componentFilesystemService = componentFilesystemService;
        this.testCaseFilesystemService = testCaseFilesystemService;
        this.objectFilesystemService = objectFilesystemService;
        this.validationService = validationService;
        this.securityService = securityService;
    }

    private Path resolveProjectPath(String projectId) {
        Project project = registryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        return Path.of(project.getPath());
    }

    @Override
    public Optional<List<TestNode>> resolveComponentNodes(String projectId, String componentId) {
        return resolveComponent(projectId, componentId).map(FlowComponent::getNodes);
    }

    @Override
    public Optional<FlowComponent> resolveComponent(String projectId, String componentId) {
        if (projectId == null || componentId == null || componentId.isBlank()) {
            return Optional.empty();
        }
        return registryService.findById(projectId)
                .flatMap(p -> componentFilesystemService.readComponent(Path.of(p.getPath()), componentId));
    }

    public List<FlowComponent> listComponents(String projectId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_READ);
        return componentFilesystemService.listAllComponents(resolveProjectPath(projectId));
    }

    public FlowComponent getComponent(String projectId, String componentId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_READ);
        return componentFilesystemService.readComponent(resolveProjectPath(projectId), componentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Component not found: " + componentId));
    }

    public FlowComponent createComponent(String projectId, FlowComponent request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        if (request.getName() == null || request.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Component name is required");
        }
        String trimmedName = request.getName().trim();
        List<FlowComponent> existing = componentFilesystemService.listAllComponents(projectPath);
        if (existing.stream().anyMatch(c -> trimmedName.equalsIgnoreCase(c.getName()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Component with name '" + trimmedName + "' already exists");
        }

        FlowComponent comp = new FlowComponent();
        comp.setId(request.getId() != null && !request.getId().isBlank()
                ? request.getId().trim()
                : "comp-" + UUID.randomUUID().toString().substring(0, 8));
        comp.setProjectId(projectId);
        comp.setName(trimmedName);
        comp.setDescription(request.getDescription());
        comp.setSchemaVersion("2.0");
        comp.setInputParameters(request.getInputParameters());
        comp.setOutputParameters(request.getOutputParameters());
        comp.setNodes(request.getNodes());
        Instant now = Instant.now();
        comp.setCreatedAt(now);
        comp.setUpdatedAt(now);

        validateComponentOrThrow(projectId, projectPath, comp, existing);
        componentFilesystemService.saveComponent(projectPath, comp);
        return comp;
    }

    public FlowComponent updateComponent(String projectId, String componentId, FlowComponent request) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        FlowComponent existingComp = componentFilesystemService.readComponent(projectPath, componentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Component not found: " + componentId));

        if (request.getName() == null || request.getName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Component name is required");
        }
        String trimmedName = request.getName().trim();
        List<FlowComponent> all = componentFilesystemService.listAllComponents(projectPath);
        if (all.stream().anyMatch(c -> !componentId.equals(c.getId()) && trimmedName.equalsIgnoreCase(c.getName()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Component with name '" + trimmedName + "' already exists");
        }

        existingComp.setName(trimmedName);
        existingComp.setDescription(request.getDescription());
        existingComp.setInputParameters(request.getInputParameters());
        existingComp.setOutputParameters(request.getOutputParameters());
        existingComp.setNodes(request.getNodes());
        existingComp.setUpdatedAt(Instant.now());

        validateComponentOrThrow(projectId, projectPath, existingComp, all);
        componentFilesystemService.saveComponent(projectPath, existingComp);
        return existingComp;
    }

    public void deleteComponent(String projectId, String componentId) {
        securityService.requirePermission(projectId, com.openautomate.model.auth.ProjectPermission.TEST_CASE_WRITE);
        Path projectPath = resolveProjectPath(projectId);

        // Guard against deleting a component referenced by any test case or another component
        for (TestCase tc : testCaseFilesystemService.listAllTestCases(projectPath)) {
            boolean used = TestNodeTreeWalker.collectAllNodes(tc.getNodes()).stream()
                    .anyMatch(w -> w.node() instanceof CallComponentNode c && componentId.equals(c.getComponentId()));
            if (used) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Component '" + componentId + "' is referenced by test case '" + tc.getName() + "'");
            }
        }
        for (FlowComponent other : componentFilesystemService.listAllComponents(projectPath)) {
            if (componentId.equals(other.getId())) continue;
            boolean used = TestNodeTreeWalker.collectAllNodes(other.getNodes()).stream()
                    .anyMatch(w -> w.node() instanceof CallComponentNode c && componentId.equals(c.getComponentId()));
            if (used) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Component '" + componentId + "' is referenced by component '" + other.getName() + "'");
            }
        }

        if (!componentFilesystemService.deleteComponent(projectPath, componentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Component not found: " + componentId);
        }
    }

    public boolean isObjectReferencedByAnyComponent(Path projectPath, String objectId) {
        if (objectId == null || objectId.isBlank()) return false;
        for (FlowComponent comp : componentFilesystemService.listAllComponents(projectPath)) {
            if (validationService.referencesObjectId(comp.getNodes(), objectId)) {
                return true;
            }
        }
        return false;
    }

    public Map<String, FlowComponent> collectTransitiveComponents(String projectId, List<TestNode> rootNodes) {
        Map<String, FlowComponent> collected = new LinkedHashMap<>();
        if (rootNodes == null || rootNodes.isEmpty()) return collected;
        Path projectPath = resolveProjectPath(projectId);
        Map<String, FlowComponent> allById = componentFilesystemService.listAllComponents(projectPath).stream()
                .collect(Collectors.toMap(FlowComponent::getId, c -> c, (a, b) -> a));

        Deque<List<TestNode>> queue = new ArrayDeque<>();
        queue.add(rootNodes);
        while (!queue.isEmpty()) {
            List<TestNode> batch = queue.poll();
            for (TestNodeTreeWalker.WalkedNode w : TestNodeTreeWalker.collectAllNodes(batch)) {
                if (w.node() instanceof CallComponentNode callNode) {
                    String cid = callNode.getComponentId();
                    if (cid != null && !cid.isBlank() && !collected.containsKey(cid)) {
                        FlowComponent comp = allById.get(cid);
                        if (comp != null) {
                            collected.put(cid, comp);
                            queue.add(comp.getNodes());
                        }
                    }
                }
            }
        }
        return collected;
    }

    private void validateComponentOrThrow(String projectId, Path projectPath, FlowComponent comp, List<FlowComponent> existing) {
        Set<String> seenParams = new HashSet<>();
        for (ComponentParameterDefinition p : comp.getInputParameters()) {
            if (p == null || p.getName() == null || p.getName().isBlank() || !p.getName().trim().matches("[a-zA-Z_][a-zA-Z0-9_]*")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid input parameter name");
            }
            if (!seenParams.add(p.getName().trim())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate input parameter: " + p.getName());
            }
        }
        Set<String> seenOutputs = new HashSet<>();
        for (ComponentParameterDefinition p : comp.getOutputParameters()) {
            if (p == null || p.getName() == null || p.getName().isBlank() || !p.getName().trim().matches("[a-zA-Z_][a-zA-Z0-9_]*")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid output parameter name");
            }
            if (!seenOutputs.add(p.getName().trim())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate output parameter: " + p.getName());
            }
        }

        // Cycle detection across components (A -> B -> A)
        Map<String, FlowComponent> graph = new HashMap<>();
        for (FlowComponent c : existing) {
            graph.put(c.getId(), c);
        }
        graph.put(comp.getId(), comp);
        detectComponentCycle(comp.getId(), graph, new HashSet<>(), new HashSet<>());

        // Validate body nodes using TestCaseValidationService
        Set<String> knownObjects = objectFilesystemService.readAllObjects(objectFilesystemService.getObjectsDirectory(projectPath))
                .stream().map(TestObject::getId).collect(Collectors.toSet());
        TestCase synthetic = new TestCase();
        synthetic.setSchemaVersion("2.0");
        synthetic.setId(comp.getId());
        synthetic.setName(comp.getName());
        synthetic.setNodes(comp.getNodes());
        TestCaseValidationResult val = validationService.validate(synthetic, knownObjects, graph);
        List<ValidationIssue> errors = val.getIssues().stream()
                .filter(i -> i.getSeverity() != null && "ERROR".equalsIgnoreCase(i.getSeverity().name()))
                .toList();
        if (!errors.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, errors.get(0).getMessage());
        }
    }

    private void detectComponentCycle(
            String componentId,
            Map<String, FlowComponent> graph,
            Set<String> visiting,
            Set<String> visited
    ) {
        if (visited.contains(componentId)) return;
        if (!visiting.add(componentId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Circular component dependency detected involving '" + componentId + "'");
        }
        FlowComponent comp = graph.get(componentId);
        if (comp != null) {
            for (TestNodeTreeWalker.WalkedNode w : TestNodeTreeWalker.collectAllNodes(comp.getNodes())) {
                if (w.node() instanceof CallComponentNode call && call.getComponentId() != null) {
                    detectComponentCycle(call.getComponentId(), graph, visiting, visited);
                }
            }
        }
        visiting.remove(componentId);
        visited.add(componentId);
    }
}
