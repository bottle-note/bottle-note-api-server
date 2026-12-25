package app.bottlenote.alcohols.service;

import static app.bottlenote.alcohols.constant.AlcoholAdminResultCode.ALCOHOL_CREATED;
import static app.bottlenote.alcohols.constant.AlcoholAdminResultCode.ALCOHOL_DELETED;
import static app.bottlenote.alcohols.constant.AlcoholAdminResultCode.ALCOHOL_UPDATED;
import static app.bottlenote.alcohols.exception.AlcoholExceptionCode.ALCOHOL_ALREADY_DELETED;
import static app.bottlenote.alcohols.exception.AlcoholExceptionCode.ALCOHOL_NOT_FOUND;
import static app.bottlenote.alcohols.exception.AlcoholExceptionCode.DISTILLERY_NOT_FOUND;
import static app.bottlenote.alcohols.exception.AlcoholExceptionCode.REGION_NOT_FOUND;
import static app.bottlenote.alcohols.exception.AlcoholExceptionCode.TASTING_TAG_MAPPING_DUPLICATE;
import static app.bottlenote.alcohols.exception.AlcoholExceptionCode.TASTING_TAG_NOT_FOUND;

import app.bottlenote.alcohols.domain.Alcohol;
import app.bottlenote.alcohols.domain.AlcoholDeleteGuard;
import app.bottlenote.alcohols.domain.AlcoholQueryRepository;
import app.bottlenote.alcohols.domain.AlcoholsTastingTags;
import app.bottlenote.alcohols.domain.AlcoholsTastingTagsRepository;
import app.bottlenote.alcohols.domain.Distillery;
import app.bottlenote.alcohols.domain.DistilleryRepository;
import app.bottlenote.alcohols.domain.Region;
import app.bottlenote.alcohols.domain.RegionRepository;
import app.bottlenote.alcohols.domain.TastingTagRepository;
import app.bottlenote.alcohols.dto.request.AdminAlcoholUpsertRequest;
import app.bottlenote.alcohols.event.payload.AlcoholLabelCatalogChangedEvent;
import app.bottlenote.alcohols.exception.AlcoholException;
import app.bottlenote.common.file.event.payload.ImageResourceActivatedEvent;
import app.bottlenote.common.file.event.payload.ImageResourceInvalidatedEvent;
import app.bottlenote.common.image.ImageUtil;
import app.bottlenote.global.dto.response.AdminResultResponse;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminAlcoholCommandService {

  private static final String REFERENCE_TYPE_ALCOHOL = "ALCOHOL";

  private final AlcoholQueryRepository alcoholQueryRepository;
  private final RegionRepository regionRepository;
  private final DistilleryRepository distilleryRepository;
  private final List<AlcoholDeleteGuard> deleteGuards;
  private final AlcoholsTastingTagsRepository alcoholsTastingTagsRepository;
  private final TastingTagRepository tastingTagRepository;
  private final ApplicationEventPublisher eventPublisher;

  @Transactional
  public AdminResultResponse createAlcohol(AdminAlcoholUpsertRequest request) {
    Region region =
        regionRepository
            .findById(request.regionId())
            .orElseThrow(() -> new AlcoholException(REGION_NOT_FOUND));
    Distillery distillery =
        distilleryRepository
            .findById(request.distilleryId())
            .orElseThrow(() -> new AlcoholException(DISTILLERY_NOT_FOUND));

    Alcohol alcohol =
        Alcohol.builder()
            .korName(request.korName())
            .engName(request.engName())
            .abv(request.abv())
            .type(request.type())
            .korCategory(request.korCategory())
            .engCategory(request.engCategory())
            .categoryGroup(request.categoryGroup())
            .region(region)
            .distillery(distillery)
            .age(request.age())
            .cask(request.cask())
            .imageUrl(request.imageUrl())
            .description(request.description())
            .volume(request.volume())
            .build();

    Alcohol saved = alcoholQueryRepository.save(alcohol);
    if (request.tastingTagIds() != null && !request.tastingTagIds().isEmpty()) {
      saveTastingTags(saved, request.tastingTagIds());
    }
    publishImageActivatedEvent(request.imageUrl(), saved.getId());

    eventPublisher.publishEvent(new AlcoholLabelCatalogChangedEvent());
    return AdminResultResponse.of(ALCOHOL_CREATED, saved.getId());
  }

  @Transactional
  public AdminResultResponse updateAlcohol(Long alcoholId, AdminAlcoholUpsertRequest request) {
    Alcohol alcohol =
        alcoholQueryRepository
            .findById(alcoholId)
            .orElseThrow(() -> new AlcoholException(ALCOHOL_NOT_FOUND));

    if (alcohol.isDeleted()) {
      throw new AlcoholException(ALCOHOL_ALREADY_DELETED);
    }

    Region region =
        regionRepository
            .findById(request.regionId())
            .orElseThrow(() -> new AlcoholException(REGION_NOT_FOUND));
    Distillery distillery =
        distilleryRepository
            .findById(request.distilleryId())
            .orElseThrow(() -> new AlcoholException(DISTILLERY_NOT_FOUND));

    String oldImageUrl = alcohol.getImageUrl();
    // null/blank imageUrl means keep existing image; do not mutate lifecycle.
    boolean keepExistingImage = request.imageUrl() == null || request.imageUrl().isBlank();
    String effectiveImageUrl = keepExistingImage ? oldImageUrl : request.imageUrl();

    alcohol.update(
        request.korName(),
        request.engName(),
        request.abv(),
        request.type(),
        request.korCategory(),
        request.engCategory(),
        request.categoryGroup(),
        region,
        distillery,
        request.age(),
        request.cask(),
        effectiveImageUrl,
        request.description(),
        request.volume());

    if (request.tastingTagIds() != null) {
      alcoholsTastingTagsRepository.deleteByAlcoholId(alcoholId);
      if (!request.tastingTagIds().isEmpty()) {
        saveTastingTags(alcohol, request.tastingTagIds());
      }
    }

    if (!keepExistingImage) {
      handleImageChange(oldImageUrl, effectiveImageUrl, alcoholId);
    }

    eventPublisher.publishEvent(new AlcoholLabelCatalogChangedEvent());
    return AdminResultResponse.of(ALCOHOL_UPDATED, alcoholId);
  }

  @Transactional
  public AdminResultResponse deleteAlcohol(Long alcoholId) {
    Alcohol alcohol =
        alcoholQueryRepository
            .findById(alcoholId)
            .orElseThrow(() -> new AlcoholException(ALCOHOL_NOT_FOUND));

    if (alcohol.isDeleted()) {
      throw new AlcoholException(ALCOHOL_ALREADY_DELETED);
    }

    // 가드가 선언한 순서(@Order)대로 확인해 거절 사유의 우선순위를 주입 순서와 무관하게 고정한다.
    deleteGuards.stream()
        .sorted(AnnotationAwareOrderComparator.INSTANCE)
        .forEach(guard -> guard.verifyDeletable(alcoholId));

    alcohol.delete();
    eventPublisher.publishEvent(new AlcoholLabelCatalogChangedEvent());
    return AdminResultResponse.of(ALCOHOL_DELETED, alcoholId);
  }

  private void saveTastingTags(Alcohol alcohol, List<Long> tagIds) {
    List<AlcoholsTastingTags> mappings =
        tagIds.stream()
            .distinct()
            .map(
                tagId ->
                    tastingTagRepository
                        .findById(tagId)
                        .orElseThrow(() -> new AlcoholException(TASTING_TAG_NOT_FOUND)))
            .map(tag -> AlcoholsTastingTags.of(alcohol, tag))
            .toList();
    try {
      alcoholsTastingTagsRepository.saveAll(mappings);
    } catch (DataIntegrityViolationException ex) {
      throw new AlcoholException(TASTING_TAG_MAPPING_DUPLICATE);
    }
  }

  private void publishImageActivatedEvent(String imageUrl, Long alcoholId) {
    if (imageUrl == null || imageUrl.isBlank()) return;

    String resourceKey = ImageUtil.extractResourceKey(imageUrl);
    if (resourceKey != null) {
      eventPublisher.publishEvent(
          ImageResourceActivatedEvent.of(List.of(resourceKey), alcoholId, REFERENCE_TYPE_ALCOHOL));
    }
  }

  private void handleImageChange(String oldImageUrl, String newImageUrl, Long alcoholId) {
    if (Objects.equals(oldImageUrl, newImageUrl)) return;

    if (oldImageUrl != null && !oldImageUrl.isBlank()) {
      String oldResourceKey = ImageUtil.extractResourceKey(oldImageUrl);
      if (oldResourceKey != null) {
        eventPublisher.publishEvent(
            ImageResourceInvalidatedEvent.of(
                List.of(oldResourceKey), alcoholId, REFERENCE_TYPE_ALCOHOL));
      }
    }

    publishImageActivatedEvent(newImageUrl, alcoholId);
  }
}
