package thesis.webplatform.catalog.admin;

import java.util.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import thesis.webplatform.account.AccountPrincipal;
import thesis.webplatform.catalog.CatalogRequestException;
import thesis.webplatform.catalog.standalone.CatalogLocalPublishedEvent;
import thesis.webplatform.catalog.standalone.CatalogStandaloneService;
import thesis.webplatform.media.*;

/** Image integrity is checked before opening the mutation transaction. */
@Service
public class CatalogAdminProductService {
    private final CatalogAdminReadService reads;
    private final CatalogAdminProductWrites writes;
    private final ObjectProvider<MediaService> media;
    private final ObjectProvider<CatalogStandaloneService> standalone;
    private final ApplicationEventPublisher events;
    @org.springframework.beans.factory.annotation.Autowired
    public CatalogAdminProductService(CatalogAdminReadService reads,CatalogAdminProductWrites writes,ObjectProvider<MediaService> media,ObjectProvider<CatalogStandaloneService> standalone,ApplicationEventPublisher events){this.reads=reads;this.writes=writes;this.media=media;this.standalone=standalone;this.events=events;}
    public CatalogAdminProductService(CatalogAdminReadService reads,CatalogAdminProductWrites writes,ObjectProvider<MediaService> media){this(reads,writes,media,null,null);}
    public CatalogAdminProductWrites.Changed create(AccountPrincipal actor,JsonNode body,String requestId){var input=CatalogProductInput.create(body);var previous=writes.replay(actor,input);var res=previous.isPresent()?previous.get():writes.create(actor,input,check(actor,input.draft().media()),requestId);return publishIfLocal(res);}
    public CatalogAdminProductWrites.Changed edit(AccountPrincipal actor,String product,JsonNode body,String requestId){
        CatalogProductInput.shape(body,false);var input=CatalogProductInput.edit(body,reads.detail(actor,product));return publishIfLocal(writes.edit(actor,product,input,check(actor,input.draft().media()),requestId));
    }
    public CatalogAdminProductWrites.Changed disable(AccountPrincipal actor,String product,JsonNode body,String requestId){
        if(body==null||!body.isObject()||body.size()!=1||!body.has("expected_revision"))throw CatalogAdminReadService.invalid();return publishIfLocal(writes.disable(actor,product,CatalogProductInput.number(body.get("expected_revision"),true),requestId));
    }
    public CatalogAdminProductWrites.Changed enable(AccountPrincipal actor,String product,JsonNode body,String requestId){
        if(body==null||!body.isObject()||body.size()!=1||!body.has("expected_revision"))throw CatalogAdminReadService.invalid();return publishIfLocal(writes.enable(actor,product,CatalogProductInput.number(body.get("expected_revision"),true),requestId));
    }
    private CatalogAdminProductWrites.Changed publishIfLocal(CatalogAdminProductWrites.Changed changed){
        var svc=standalone==null?null:standalone.getIfAvailable();
        if(svc!=null&&svc.isAutoPublishLocal()&&"PENDING".equals(changed.state())){
            svc.publishLatestGeneration();
            if(events!=null)events.publishEvent(CatalogLocalPublishedEvent.product(changed.product_id()));
            return new CatalogAdminProductWrites.Changed(changed.product_id(),changed.revision(),changed.disabled(),changed.generation_id(),changed.job_id(),"AVAILABLE");
        }
        return changed;
    }
    private Map<String,MediaMetadataService.Asset> check(AccountPrincipal actor,List<CatalogProductInput.Media> images){
        var checked=new HashMap<String,MediaMetadataService.Asset>();
        for(var image:images)if(image.assetId()!=null&&!checked.containsKey(image.assetId())){
            var service=media.getIfAvailable();if(service==null)throw new CatalogRequestException(503,"MEDIA_SERVICE_UNAVAILABLE","Chưa cấu hình kho ảnh; vui lòng chọn URL HTTPS hoặc bổ sung cấu hình.");
            checked.put(image.assetId(),service.checkAttachment(image.assetId(),actor));
        }
        return Map.copyOf(checked);
    }
}
