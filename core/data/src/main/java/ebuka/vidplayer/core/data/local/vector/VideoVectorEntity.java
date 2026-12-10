package ebuka.vidplayer.core.data.local.vector;

import io.objectbox.annotation.Entity;
import io.objectbox.annotation.HnswIndex;
import io.objectbox.annotation.Id;
import io.objectbox.annotation.Index;
import io.objectbox.annotation.VectorDistanceType;

@Entity
public class VideoVectorEntity {
    public static final long TIMESTAMP_TITLE = -1L;
    public static final long TIMESTAMP_THUMBNAIL = -2L;
    public static final int PASS_FAST = 1;
    public static final int PASS_DEEP = 2;

    @Id
    public long id;

    @Index
    public String videoId;

    @Index
    public String sourceId;

    public long timestampMs;

    public int passLevel;

    @Index
    public String modelVersion;

    public long indexedAtMs;

    @HnswIndex(dimensions = 512, distanceType = VectorDistanceType.COSINE)
    public float[] embedding;

    public VideoVectorEntity() {
    }

    public VideoVectorEntity(
        long id,
        String videoId,
        String sourceId,
        long timestampMs,
        int passLevel,
        String modelVersion,
        long indexedAtMs,
        float[] embedding
    ) {
        this.id = id;
        this.videoId = videoId;
        this.sourceId = sourceId;
        this.timestampMs = timestampMs;
        this.passLevel = passLevel;
        this.modelVersion = modelVersion;
        this.indexedAtMs = indexedAtMs;
        this.embedding = embedding;
    }
}
