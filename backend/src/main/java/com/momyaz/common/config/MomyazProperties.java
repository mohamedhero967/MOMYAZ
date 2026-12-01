package com.momyaz.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "momyaz")
public class MomyazProperties {

    private Cors cors = new Cors();
    private Jwt jwt = new Jwt();
    private Storage storage = new Storage();
    private Ai ai = new Ai();
    private Livekit livekit = new Livekit();
    private Push push = new Push();
    private Transcription transcription = new Transcription();
    private Seed seed = new Seed();
    private Payments payments = new Payments();
    private Video video = new Video();
    private Email email = new Email();

    public Cors getCors() { return cors; }
    public void setCors(Cors cors) { this.cors = cors; }
    public Jwt getJwt() { return jwt; }
    public void setJwt(Jwt jwt) { this.jwt = jwt; }
    public Storage getStorage() { return storage; }
    public void setStorage(Storage storage) { this.storage = storage; }
    public Ai getAi() { return ai; }
    public void setAi(Ai ai) { this.ai = ai; }
    public Livekit getLivekit() { return livekit; }
    public void setLivekit(Livekit livekit) { this.livekit = livekit; }
    public Push getPush() { return push; }
    public void setPush(Push push) { this.push = push; }
    public Transcription getTranscription() { return transcription; }
    public void setTranscription(Transcription transcription) { this.transcription = transcription; }
    public Seed getSeed() { return seed; }
    public void setSeed(Seed seed) { this.seed = seed; }
    public Payments getPayments() { return payments; }
    public void setPayments(Payments payments) { this.payments = payments; }
    public Video getVideo() { return video; }
    public void setVideo(Video video) { this.video = video; }
    public Email getEmail() { return email; }
    public void setEmail(Email email) { this.email = email; }

    public static class Cors {
        private List<String> allowedOrigins = List.of("http://localhost:3000", "http://localhost:5173");
        public List<String> getAllowedOrigins() { return allowedOrigins; }
        public void setAllowedOrigins(List<String> allowedOrigins) { this.allowedOrigins = allowedOrigins; }
    }

    public static class Jwt {
        private String secret;
        private long accessExpirationSeconds = 900;
        private long refreshExpirationSeconds = 604800;
        public String getSecret() { return secret; }
        public void setSecret(String secret) { this.secret = secret; }
        public long getAccessExpirationSeconds() { return accessExpirationSeconds; }
        public void setAccessExpirationSeconds(long accessExpirationSeconds) { this.accessExpirationSeconds = accessExpirationSeconds; }
        public long getRefreshExpirationSeconds() { return refreshExpirationSeconds; }
        public void setRefreshExpirationSeconds(long refreshExpirationSeconds) { this.refreshExpirationSeconds = refreshExpirationSeconds; }
    }

    public static class Storage {
        private String provider = "s3";
        private String localDir = ".momyaz-storage";
        private long maxMaterialSizeBytes = 26214400;
        private long maxSubmissionSizeBytes = 26214400;
        private S3 s3 = new S3();
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getLocalDir() { return localDir; }
        public void setLocalDir(String localDir) { this.localDir = localDir; }
        public long getMaxMaterialSizeBytes() { return maxMaterialSizeBytes; }
        public void setMaxMaterialSizeBytes(long maxMaterialSizeBytes) { this.maxMaterialSizeBytes = maxMaterialSizeBytes; }
        public long getMaxSubmissionSizeBytes() { return maxSubmissionSizeBytes; }
        public void setMaxSubmissionSizeBytes(long maxSubmissionSizeBytes) { this.maxSubmissionSizeBytes = maxSubmissionSizeBytes; }
        public S3 getS3() { return s3; }
        public void setS3(S3 s3) { this.s3 = s3; }
    }

    public static class S3 {
        private String endpoint;
        private String region = "us-east-1";
        private String bucket = "momyaz-materials";
        private String accessKey;
        private String secretKey;
        private boolean pathStyleAccess = true;
        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
        public String getRegion() { return region; }
        public void setRegion(String region) { this.region = region; }
        public String getBucket() { return bucket; }
        public void setBucket(String bucket) { this.bucket = bucket; }
        public String getAccessKey() { return accessKey; }
        public void setAccessKey(String accessKey) { this.accessKey = accessKey; }
        public String getSecretKey() { return secretKey; }
        public void setSecretKey(String secretKey) { this.secretKey = secretKey; }
        public boolean isPathStyleAccess() { return pathStyleAccess; }
        public void setPathStyleAccess(boolean pathStyleAccess) { this.pathStyleAccess = pathStyleAccess; }
    }

    public static class Ai {
        private String provider = "fake";
        private int embeddingDimensions = 768;
        private double ragMinSimilarity = 0.20;
        private Gemini gemini = new Gemini();
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public int getEmbeddingDimensions() { return embeddingDimensions; }
        public void setEmbeddingDimensions(int embeddingDimensions) { this.embeddingDimensions = embeddingDimensions; }
        public double getRagMinSimilarity() { return ragMinSimilarity; }
        public void setRagMinSimilarity(double ragMinSimilarity) { this.ragMinSimilarity = ragMinSimilarity; }
        public Gemini getGemini() { return gemini; }
        public void setGemini(Gemini gemini) { this.gemini = gemini; }
    }

    public static class Gemini {
        private String apiKey;
        private String baseUrl = "https://generativelanguage.googleapis.com";
        private String generationModel = "gemini-2.0-flash";
        private String embeddingModel = "text-embedding-004";
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getGenerationModel() { return generationModel; }
        public void setGenerationModel(String generationModel) { this.generationModel = generationModel; }
        public String getEmbeddingModel() { return embeddingModel; }
        public void setEmbeddingModel(String embeddingModel) { this.embeddingModel = embeddingModel; }
    }

    public static class Livekit {
        private String provider = "fake";
        private String url;
        private String httpUrl;
        private String apiKey;
        private String apiSecret;
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getHttpUrl() { return httpUrl; }
        public void setHttpUrl(String httpUrl) { this.httpUrl = httpUrl; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getApiSecret() { return apiSecret; }
        public void setApiSecret(String apiSecret) { this.apiSecret = apiSecret; }
    }

    public static class Push {
        private String provider = "noop";
        private Fcm fcm = new Fcm();
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public Fcm getFcm() { return fcm; }
        public void setFcm(Fcm fcm) { this.fcm = fcm; }
    }

    public static class Fcm {
        private String projectId;
        private String serverKey;
        public String getProjectId() { return projectId; }
        public void setProjectId(String projectId) { this.projectId = projectId; }
        public String getServerKey() { return serverKey; }
        public void setServerKey(String serverKey) { this.serverKey = serverKey; }
    }

    public static class Transcription {
        private String provider = "fake";
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
    }

    public static class Seed {
        private boolean enabled = false;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public static class Payments {
        private boolean enabled = true;
        private String provider = "sandbox";
        private String webhookSecret = "sandbox-webhook-secret-change-in-prod-32chars";
        private String defaultCurrency = "USD";
        private boolean revokeAccessOnRefund = true;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getWebhookSecret() { return webhookSecret; }
        public void setWebhookSecret(String webhookSecret) { this.webhookSecret = webhookSecret; }
        public String getDefaultCurrency() { return defaultCurrency; }
        public void setDefaultCurrency(String defaultCurrency) { this.defaultCurrency = defaultCurrency; }
        public boolean isRevokeAccessOnRefund() { return revokeAccessOnRefund; }
        public void setRevokeAccessOnRefund(boolean revokeAccessOnRefund) { this.revokeAccessOnRefund = revokeAccessOnRefund; }
    }

    public static class Video {
        private String provider = "local-stream";
        private long maxVideoSizeBytes = 524288000L;
        private long playbackTokenTtlSeconds = 300;
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public long getMaxVideoSizeBytes() { return maxVideoSizeBytes; }
        public void setMaxVideoSizeBytes(long maxVideoSizeBytes) { this.maxVideoSizeBytes = maxVideoSizeBytes; }
        public long getPlaybackTokenTtlSeconds() { return playbackTokenTtlSeconds; }
        public void setPlaybackTokenTtlSeconds(long playbackTokenTtlSeconds) { this.playbackTokenTtlSeconds = playbackTokenTtlSeconds; }
    }

    public static class Email {
        private String provider = "dev-log";
        private String from = "noreply@momyaz.local";
        private String frontendBaseUrl = "http://localhost:3000";
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getFrom() { return from; }
        public void setFrom(String from) { this.from = from; }
        public String getFrontendBaseUrl() { return frontendBaseUrl; }
        public void setFrontendBaseUrl(String frontendBaseUrl) { this.frontendBaseUrl = frontendBaseUrl; }
    }
}
