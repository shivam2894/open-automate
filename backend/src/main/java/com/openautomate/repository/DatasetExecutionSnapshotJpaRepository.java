package com.openautomate.repository;

import com.openautomate.repository.entity.DatasetExecutionSnapshotEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DatasetExecutionSnapshotJpaRepository extends JpaRepository<DatasetExecutionSnapshotEntity, String> {

    List<DatasetExecutionSnapshotEntity> findBySuiteExecutionId(String suiteExecutionId);

    Optional<DatasetExecutionSnapshotEntity> findBySuiteExecutionIdAndDatasetSha256(String suiteExecutionId, String datasetSha256);

    @Query(value = """
        INSERT INTO dataset_execution_snapshots (
            id, suite_execution_id, dataset_id, dataset_name, dataset_version,
            dataset_sha256, format, row_count, columns, normalized_rows, captured_at
        ) VALUES (
            :id, :suiteExecutionId, :datasetId, :datasetName, :datasetVersion,
            :datasetSha256, :format, :rowCount, CAST(:columns AS jsonb), CAST(:normalizedRows AS jsonb), CURRENT_TIMESTAMP
        )
        ON CONFLICT (suite_execution_id, dataset_sha256) DO UPDATE
        SET captured_at = dataset_execution_snapshots.captured_at
        RETURNING id
        """, nativeQuery = true)
    String insertOrReuseSnapshot(
            @Param("id") String id,
            @Param("suiteExecutionId") String suiteExecutionId,
            @Param("datasetId") String datasetId,
            @Param("datasetName") String datasetName,
            @Param("datasetVersion") int datasetVersion,
            @Param("datasetSha256") String datasetSha256,
            @Param("format") String format,
            @Param("rowCount") int rowCount,
            @Param("columns") String columns,
            @Param("normalizedRows") String normalizedRows
    );
}
