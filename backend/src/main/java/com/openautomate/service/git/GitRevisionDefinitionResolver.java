package com.openautomate.service.git;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.openautomate.exception.GitOperationException;
import com.openautomate.exception.InvalidGitRevisionException;
import com.openautomate.exception.TestCaseNotFoundException;
import com.openautomate.exception.TestObjectNotFoundException;
import com.openautomate.exception.TestSuiteNotFoundException;
import com.openautomate.model.ProjectDescriptor;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestObject;
import com.openautomate.model.suite.TestSuite;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Service providing immutable-revision resolution of test definitions directly from Git commit trees.
 * Ensures that executions load test cases, suites, and referenced object repositories from the exact
 * commit SHA recorded at execution launch, completely isolated from concurrent working-tree mutations.
 */
@Service
public class GitRevisionDefinitionResolver {

    private static final Logger log = LoggerFactory.getLogger(GitRevisionDefinitionResolver.class);

    private final ObjectMapper yamlMapper = new ObjectMapper(new YAMLFactory())
            .registerModule(new JavaTimeModule())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * Reads a TestCase definition from an exact Git commit tree.
     */
    public TestCase readTestCaseAtRevision(Path projectPath, String revisionSha, String testCaseId) {
        String relativePath = "tests/" + testCaseId + ".yaml";
        byte[] bytes = readFileBytesAtRevision(projectPath, revisionSha, relativePath);
        if (bytes == null) {
            throw new TestCaseNotFoundException(testCaseId);
        }
        try {
            return yamlMapper.readValue(bytes, TestCase.class);
        } catch (IOException e) {
            log.error("Failed to parse TestCase '{}' from Git revision {}: {}", testCaseId, revisionSha, e.getMessage());
            throw new GitOperationException("Corrupt test case definition at Git revision " + revisionSha + ": " + e.getMessage(), e);
        }
    }

    /**
     * Reads a TestObject definition from an exact Git commit tree.
     */
    public TestObject readObjectAtRevision(Path projectPath, String revisionSha, String objectId) {
        String relativePath = "objects/" + objectId + ".yaml";
        byte[] bytes = readFileBytesAtRevision(projectPath, revisionSha, relativePath);
        if (bytes == null) {
            throw new TestObjectNotFoundException(objectId);
        }
        try {
            return yamlMapper.readValue(bytes, TestObject.class);
        } catch (IOException e) {
            log.error("Failed to parse TestObject '{}' from Git revision {}: {}", objectId, revisionSha, e.getMessage());
            throw new GitOperationException("Corrupt test object definition at Git revision " + revisionSha + ": " + e.getMessage(), e);
        }
    }

    /**
     * Reads a TestSuite definition from an exact Git commit tree.
     */
    public TestSuite readTestSuiteAtRevision(Path projectPath, String revisionSha, String suiteId) {
        String relativePath = "suites/" + suiteId + ".yaml";
        byte[] bytes = readFileBytesAtRevision(projectPath, revisionSha, relativePath);
        if (bytes == null) {
            throw new TestSuiteNotFoundException(suiteId);
        }
        try {
            return yamlMapper.readValue(bytes, TestSuite.class);
        } catch (IOException e) {
            log.error("Failed to parse TestSuite '{}' from Git revision {}: {}", suiteId, revisionSha, e.getMessage());
            throw new GitOperationException("Corrupt test suite definition at Git revision " + revisionSha + ": " + e.getMessage(), e);
        }
    }

    /**
     * Reads the ProjectDescriptor (automate.yaml) from an exact Git commit tree.
     */
    public ProjectDescriptor readDescriptorAtRevision(Path projectPath, String revisionSha) {
        byte[] bytes = readFileBytesAtRevision(projectPath, revisionSha, "automate.yaml");
        if (bytes == null) {
            return null;
        }
        try {
            return yamlMapper.readValue(bytes, ProjectDescriptor.class);
        } catch (IOException e) {
            log.error("Failed to parse automate.yaml from Git revision {}: {}", revisionSha, e.getMessage());
            throw new GitOperationException("Corrupt automate.yaml at Git revision " + revisionSha + ": " + e.getMessage(), e);
        }
    }

    /**
     * Reads all TestObject definitions present in the objects/ folder of an exact Git commit tree.
     */
    public List<TestObject> readAllObjectsAtRevision(Path projectPath, String revisionSha) {
        List<TestObject> objects = new ArrayList<>();
        try (Git git = Git.open(projectPath.toFile())) {
            Repository repo = git.getRepository();
            ObjectId commitId = repo.resolve(revisionSha);
            if (commitId == null) {
                throw new InvalidGitRevisionException(revisionSha);
            }
            try (RevWalk revWalk = new RevWalk(repo)) {
                RevCommit commit = revWalk.parseCommit(commitId);
                RevTree tree = commit.getTree();

                try (TreeWalk treeWalk = new TreeWalk(repo)) {
                    treeWalk.addTree(tree);
                    treeWalk.setRecursive(true);

                    while (treeWalk.next()) {
                        String path = treeWalk.getPathString();
                        if (path.startsWith("objects/") && path.endsWith(".yaml")) {
                            ObjectId blobId = treeWalk.getObjectId(0);
                            ObjectLoader loader = repo.open(blobId);
                            try {
                                TestObject obj = yamlMapper.readValue(loader.getBytes(), TestObject.class);
                                objects.add(obj);
                            } catch (Exception ex) {
                                log.warn("Skipping unparseable object at path '{}' in revision {}: {}", path, revisionSha, ex.getMessage());
                            }
                        }
                    }
                }
            }
            return objects;
        } catch (InvalidGitRevisionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to read objects at revision {} for project {}: {}", revisionSha, projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to read objects at Git revision " + revisionSha + ": " + e.getMessage(), e);
        }
    }

    /**
     * Internal helper to load raw file bytes for a relative path from an immutable Git revision tree.
     * Returns null if the path does not exist in the commit tree.
     */
    private byte[] readFileBytesAtRevision(Path projectPath, String revisionSha, String relativePath) {
        String normalizedPath = relativePath.replace('\\', '/');
        try (Git git = Git.open(projectPath.toFile())) {
            Repository repo = git.getRepository();
            ObjectId commitId = repo.resolve(revisionSha);
            if (commitId == null) {
                throw new InvalidGitRevisionException(revisionSha);
            }
            try (RevWalk revWalk = new RevWalk(repo)) {
                RevCommit commit;
                try {
                    commit = revWalk.parseCommit(commitId);
                } catch (org.eclipse.jgit.errors.MissingObjectException | org.eclipse.jgit.errors.IncorrectObjectTypeException e) {
                    throw new InvalidGitRevisionException(revisionSha);
                }
                RevTree tree = commit.getTree();

                try (TreeWalk treeWalk = TreeWalk.forPath(repo, normalizedPath, tree)) {
                    if (treeWalk == null) {
                        return null;
                    }
                    ObjectId blobId = treeWalk.getObjectId(0);
                    ObjectLoader loader = repo.open(blobId);
                    return loader.getBytes();
                }
            }
        } catch (InvalidGitRevisionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error reading '{}' at revision {} in {}: {}", relativePath, revisionSha, projectPath, e.getMessage(), e);
            throw new GitOperationException(String.format("Error reading '%s' at Git revision '%s': %s",
                    relativePath, revisionSha, e.getMessage()), e);
        }
    }
}
