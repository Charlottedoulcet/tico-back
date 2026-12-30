package com.femcoders.tico.repository;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.test.context.ActiveProfiles;

import com.femcoders.tico.entity.Label;

@DataJpaTest
@ActiveProfiles("test")
class LabelRepositoryTest {

    @Autowired
    private LabelRepository labelRepository;

    private Label mockLabel;

    @BeforeEach
    void setUp() {
        mockLabel = new Label();
        mockLabel.setName("Software");
        mockLabel.setColor("#ff0000");
        mockLabel.setIsActive(true);
        labelRepository.save(mockLabel);
    }

    @Test
    void findByIsActiveTrue_ShouldReturnActiveLabels() {

        List<Label> result = labelRepository.findByIsActiveTrue();

        assertEquals(1, result.size());
        assertTrue(result.get(0).getIsActive());
    }

    @Test
    void existsByNameIgnoreCase_ShouldReturnTrue_WhenExists() {

        boolean exists = labelRepository.existsByNameIgnoreCase("software");

        assertTrue(exists);
    }

    @Test
    void existsByNameIgnoreCase_ShouldReturnFalse_WhenNotExists() {

        boolean exists = labelRepository.existsByNameIgnoreCase("Hardware");

        assertFalse(exists);
    }

    @Test
    void existsByNameIgnoreCaseAndIdNot_ShouldReturnTrue_WhenAnotherLabelHasName() {

        boolean exists = labelRepository.existsByNameIgnoreCaseAndIdNot("SOFTWARE", mockLabel.getId() + 1);

        assertTrue(exists);
    }

    @Test
    void existsByNameIgnoreCaseAndIdNot_ShouldReturnFalse_WhenOnlyOwnLabelHasName() {

        boolean exists = labelRepository.existsByNameIgnoreCaseAndIdNot("software", mockLabel.getId());

        assertFalse(exists);
    }

    @Test
    void findByNameContainingIgnoreCase_ShouldReturnMatchingLabels() {

        List<Label> result = labelRepository.findByNameContainingIgnoreCase("soft", PageRequest.of(0, 20)).getContent();

        assertEquals(1, result.size());
        assertEquals("Software", result.get(0).getName());
    }

    @Test
    void findAll_ShouldThrowPropertyReferenceException_WhenSortFieldIsUnknown() {
        PageRequest request = PageRequest.of(0, 20, Sort.by("doesNotExist"));

        PropertyReferenceException ex = assertThrows(PropertyReferenceException.class,
                () -> labelRepository.findAll(request));

        assertEquals("doesNotExist", ex.getPropertyName());
    }

    @Test
    void findAll_ShouldReturnLabels_WhenSortFieldIsValid() {
        PageRequest request = PageRequest.of(0, 20, Sort.by("name"));

        assertEquals(1, labelRepository.findAll(request).getTotalElements());
    }
}
