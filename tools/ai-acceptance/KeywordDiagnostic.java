import com.peng.tingshu.ai.config.AiProperties;
import com.peng.tingshu.ai.config.KnowledgeSyncProperties;
import com.peng.tingshu.ai.service.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class KeywordDiagnostic {
    public static void main(String[] args) throws Exception {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(Path.of(args[0]))) { properties.load(reader); }
        String url = properties.getProperty("spring.datasource.url").replaceFirst("//[^/]+/", "//127.0.0.1:13308/");
        var datasource = new DriverManagerDataSource(url, properties.getProperty("spring.datasource.username"), properties.getProperty("spring.datasource.password"));
        var jdbc = new JdbcTemplate(datasource);
        var transactions = new DataSourceTransactionManager(datasource);
        var metrics = new AiKnowledgeMetrics(jdbc, new KnowledgeSyncProperties());
        var store = new KnowledgeSyncStore(jdbc, transactions, new KnowledgeSyncProperties(), new AiProperties());
        var knowledge = new KnowledgeBaseService(store, null, null, transactions, metrics, null);
        try { System.out.println("KEYWORD_VALID_CANDIDATES=" + knowledge.keywordCandidates("字幕如何上传", 16).size()); }
        catch (RuntimeException failure) {
            System.out.println("KEYWORD_FAILURE=" + failure.getClass().getSimpleName());
            Throwable cause = failure; while (cause.getCause() != null) cause = cause.getCause();
            if (cause instanceof java.sql.SQLException sql) System.out.println("SQL_STATE=" + sql.getSQLState() + ";CODE=" + sql.getErrorCode() + ";DETAIL=" + sql.getMessage());
            throw failure;
        } finally { metrics.close(); }
    }
}
