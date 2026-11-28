package com.kyr.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.storage.Bucket;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.cloud.FirestoreClient;
import com.google.firebase.cloud.StorageClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.FileInputStream;
import java.io.InputStream;

/**
 * Initialises Firebase Admin (Auth, Firestore, Storage) when credentials are available.
 * Without credentials the app runs in "local dev mode": auth is bypassed with a dev user and
 * data is kept in memory, so the project can be tried without any cloud setup.
 */
@Component
public class FirebaseServices {

    private static final Logger log = LoggerFactory.getLogger(FirebaseServices.class);

    private final FirebaseAuth auth;
    private final Firestore firestore;
    private final Bucket bucket;

    public FirebaseServices(KyrProperties props) {
        FirebaseAuth a = null;
        Firestore f = null;
        Bucket b = null;
        try {
            GoogleCredentials credentials = loadCredentials(props.firebase().credentialsPath());
            if (credentials != null) {
                FirebaseOptions.Builder options = FirebaseOptions.builder().setCredentials(credentials);
                if (notBlank(props.firebase().projectId())) options.setProjectId(props.firebase().projectId());
                if (notBlank(props.firebase().storageBucket())) options.setStorageBucket(props.firebase().storageBucket());
                FirebaseApp app = FirebaseApp.getApps().isEmpty()
                        ? FirebaseApp.initializeApp(options.build())
                        : FirebaseApp.getInstance();
                a = FirebaseAuth.getInstance(app);
                f = FirestoreClient.getFirestore(app);
                if (notBlank(props.firebase().storageBucket())) b = StorageClient.getInstance(app).bucket();
                log.info("Firebase initialised (project={}, storage={})", app.getOptions().getProjectId(), b != null);
            }
        } catch (Exception e) {
            log.warn("Firebase could not be initialised, falling back to local dev mode: {}", e.getMessage());
            a = null; f = null; b = null;
        }
        if (a == null) {
            log.warn("=== LOCAL DEV MODE: no Firebase credentials. Auth is bypassed and data is stored in memory. ===");
        }
        this.auth = a;
        this.firestore = f;
        this.bucket = b;
    }

    private static GoogleCredentials loadCredentials(String path) throws Exception {
        if (notBlank(path)) {
            try (InputStream in = new FileInputStream(path)) {
                return GoogleCredentials.fromStream(in);
            }
        }
        if (notBlank(System.getenv("GOOGLE_APPLICATION_CREDENTIALS"))) {
            return GoogleCredentials.getApplicationDefault();
        }
        return null;
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }

    public boolean enabled() { return auth != null; }
    public FirebaseAuth auth() { return auth; }
    public Firestore firestore() { return firestore; }
    public Bucket bucket() { return bucket; }
}
