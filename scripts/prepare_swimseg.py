#!/usr/bin/env python3
"""Prepare SWIMSEG images and masks for model training and testing."""

import argparse
import csv
import json
import random
import shutil
import sys
from collections import Counter, defaultdict
from pathlib import Path

try:
    from PIL import Image, UnidentifiedImageError
except ImportError:
    sys.exit('Pillow is required. Install it with: python -m pip install Pillow')

SPLITS = {'train': 0.70, 'validation': 0.15, 'test': 0.15}
CLASSES = ('clear', 'few_clouds', 'partly_cloudy', 'mostly_cloudy', 'overcast')

# 1. READ AND CHECK INPUT DATA

def coverage_class(fraction):
    if fraction <= 0.10:
        return 'clear'
    if fraction <= 0.40:
        return 'few_clouds'
    if fraction <= 0.70:
        return 'partly_cloudy'
    if fraction < 0.90:
        return 'mostly_cloudy'
    return 'overcast'

def read_metadata(source):
    metadata_path = source / 'metadata.csv'
    with metadata_path.open(encoding='utf-8-sig', newline='') as file:
        reader = csv.DictReader(file)
        required_columns = {'Number', 'Date', 'Time'}
        if not required_columns.issubset(reader.fieldnames or []):
            raise ValueError('metadata.csv must have Number, Date and Time columns')
        rows = list(reader)

    if not rows:
        raise ValueError('metadata.csv is empty')
    return rows

def inspect_image_and_mask(image_path, mask_path, number):
    with Image.open(image_path) as image, Image.open(mask_path) as mask:
        if image.mode != 'RGB' or mask.mode != 'L' or image.size != mask.size:
            raise ValueError(f'Unexpected image/mask format or size for {number}')

        histogram = mask.histogram()
        if sum(histogram[1:255]):
            raise ValueError(f'Mask {number} contains values other than 0 and 255')

        cloud_pixels = histogram[255]
        total_pixels = image.width * image.height
        return cloud_pixels / total_pixels

def check_file_names(directory, expected_names):
    actual_names = {path.name for path in directory.glob('*.png')}
    missing_names = expected_names - actual_names
    extra_names = actual_names - expected_names
    if missing_names or extra_names:
        raise ValueError(
            f'Unmatched files in {directory}: '
            f'{len(missing_names)} missing, {len(extra_names)} extra'
        )

def read_samples(source):
    image_dir = source / 'images'
    mask_dir = source / 'GTmaps'
    rows = read_metadata(source)
    seen_numbers = set()
    samples = []

    for row in rows:
        number = row['Number']
        date = row['Date']
        capture_time = row['Time']

        if not number.isdigit() or number in seen_numbers:
            raise ValueError(f'Invalid or duplicate image number: {number!r}')
        if len(date) != 8 or not date.isdigit() or not capture_time.isdigit():
            raise ValueError(f'Invalid date or time for {number}')
        seen_numbers.add(number)

        image_path = image_dir / f'{number}.png'
        mask_path = mask_dir / f'{number}_GT.png'
        cloud_fraction = inspect_image_and_mask(image_path, mask_path, number)

        samples.append({
            'id': number,
            'date': date,
            'time': capture_time,
            'image_source': image_path,
            'mask_source': mask_path,
            'coverage': cloud_fraction,
            'class': coverage_class(cloud_fraction),
        })

    expected_images = {f'{number}.png' for number in seen_numbers}
    expected_masks = {f'{number}_GT.png' for number in seen_numbers}
    check_file_names(image_dir, expected_images)
    check_file_names(mask_dir, expected_masks)
    return samples

# 2. SPLIT DATA BY CAPTURE DATE

def group_samples_by_date(samples):
    groups = defaultdict(list)
    for sample in samples:
        groups[sample['date']].append(sample)
    return groups

def calculate_split_score(counts, classes, total_images, total_classes):
    score = 0.0
    for split_name, ratio in SPLITS.items():
        expected_images = total_images * ratio
        image_difference = counts[split_name] - expected_images
        score += 3 * image_difference ** 2 / expected_images

        for label in CLASSES:
            expected_class = total_classes[label] * ratio
            if expected_class:
                difference = classes[split_name][label] - expected_class
                score += difference ** 2 / (expected_class + 1)
                if not classes[split_name][label]:
                    score += 25
    return score

def choose_split(samples, seed, attempts):
    groups = group_samples_by_date(samples)
    dates = sorted(groups)
    if len(dates) < 3:
        raise ValueError('At least three different capture dates are required')

    total_classes = Counter(sample['class'] for sample in samples)
    group_classes = {}
    for date in dates:
        group_classes[date] = Counter(sample['class'] for sample in groups[date])

    generator = random.Random(seed)
    split_names = list(SPLITS)
    weights = list(SPLITS.values())
    best_score = float('inf')
    best_assignment = None

    for _ in range(attempts):
        assignment = generator.choices(split_names, weights=weights, k=len(dates))
        image_counts = {name: 0 for name in split_names}
        class_counts = {name: Counter() for name in split_names}

        for date, split_name in zip(dates, assignment):
            image_counts[split_name] += len(groups[date])
            class_counts[split_name].update(group_classes[date])

        if any(image_counts[name] == 0 for name in split_names):
            continue

        score = calculate_split_score(image_counts, class_counts, len(samples), total_classes)
        if score < best_score:
            best_score = score
            best_assignment = dict(zip(dates, assignment))

    if best_assignment is None:
        raise ValueError('Could not create three nonempty splits; increase --attempts')
    return best_assignment

# 3. SAVE PREPARED DATA AND REPORTS

def create_output_directories(output):
    output.mkdir(parents=True)
    for split_name in SPLITS:
        (output / split_name / 'images').mkdir(parents=True)
        (output / split_name / 'masks').mkdir()

def save_image_and_mask(sample, split_name, output):
    image_path = Path(split_name) / 'images' / f"{sample['id']}.png"
    mask_path = Path(split_name) / 'masks' / f"{sample['id']}.png"
    shutil.copyfile(sample['image_source'], output / image_path)

    with Image.open(sample['mask_source']) as mask:
        conversion_table = [0] * 255 + [1]
        normalized_mask = mask.point(conversion_table)
        normalized_mask.save(output / mask_path)
    return image_path, mask_path

def save_manifest(output, rows):
    with (output / 'manifest.csv').open('w', encoding='utf-8', newline='') as file:
        writer = csv.DictWriter(file, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)

def save_summary(output, stats, total_images, seed, attempts):
    summary = {
        'source': 'SWIMSEG',
        'seed': seed,
        'attempts': attempts,
        'mask_values': {'sky': 0, 'cloud': 1},
        'total_images': total_images,
        'splits': {},
    }
    for split_name in SPLITS:
        result = stats[split_name]
        summary['splits'][split_name] = {
            'images': result['images'],
            'fraction': round(result['images'] / total_images, 4),
            'dates': sorted(result['dates']),
            'classes': {label: result['classes'][label] for label in CLASSES},
        }

    summary_path = output / 'summary.json'
    summary_path.write_text(json.dumps(summary, indent=2) + '\n', encoding='utf-8')
    return summary

def save_prepared_data(samples, assignment, output, seed, attempts):
    create_output_directories(output)
    rows = []
    stats = {
        name: {'images': 0, 'dates': set(), 'classes': Counter()}
        for name in SPLITS
    }

    for sample in sorted(samples, key=lambda item: item['id']):
        split_name = assignment[sample['date']]
        image_path, mask_path = save_image_and_mask(sample, split_name, output)

        rows.append({
            'id': sample['id'],
            'split': split_name,
            'date': sample['date'],
            'time': sample['time'],
            'image': image_path.as_posix(),
            'mask': mask_path.as_posix(),
            'cloud_fraction': f"{sample['coverage']:.8f}",
            'coverage_class': sample['class'],
        })
        stats[split_name]['images'] += 1
        stats[split_name]['dates'].add(sample['date'])
        stats[split_name]['classes'][sample['class']] += 1

    save_manifest(output, rows)
    return save_summary(output, stats, len(samples), seed, attempts)


def prepare(source, output, seed, attempts):
    source = source.resolve()
    output = output.resolve()
    if not source.is_dir():
        raise ValueError(f'Source directory does not exist: {source}')
    if output.exists():
        raise ValueError(f'Output already exists; choose a new directory: {output}')
    if source in output.parents or output in source.parents:
        raise ValueError('Source and output must be separate directories')

    samples = read_samples(source)
    assignment = choose_split(samples, seed, attempts)
    return save_prepared_data(samples, assignment, output, seed, attempts)

# 4. RUN FROM THE TERMINAL

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', required=True, type=Path, help='SWIMSEG directory containing images, GTmaps and metadata.csv')
    parser.add_argument('--output', required=True, type=Path, help='New output directory outside the source')
    parser.add_argument('--seed', type=int, default=42)
    parser.add_argument('--attempts', type=int, default=30000)
    args = parser.parse_args()
    if args.attempts < 1:
        parser.error('--attempts must be positive')

    try:
        summary = prepare(args.source, args.output, args.seed, args.attempts)
    except (OSError, ValueError, UnidentifiedImageError) as error:
        sys.exit(f'Error: {error}')

    for split_name, info in summary['splits'].items():
        print(f"{split_name}: {info['images']} images ({info['fraction']:.1%}), {len(info['dates'])} dates")
    print(f'Prepared dataset: {args.output}')


if __name__ == '__main__':
    main()
