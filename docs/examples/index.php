<?php
declare(strict_types=1);

header('Content-Type: text/html; charset=UTF-8');

$extensions = [
    'mp3', 'm4a', 'm4b', 'aac', 'ogg', 'oga', 'opus', 'flac', 'wav', 'mka', 'wma',
    'jpg', 'jpeg', 'png', 'webp',
];
$names = scandir(__DIR__);
if ($names === false) {
    http_response_code(500);
    exit('Unable to read this folder.');
}

$entries = [];
foreach ($names as $name) {
    if ($name === '.' || $name === '..' || $name[0] === '.') {
        continue;
    }

    $path = __DIR__ . DIRECTORY_SEPARATOR . $name;
    if (is_link($path)) {
        continue;
    }

    $isDirectory = is_dir($path);
    $extension = strtolower(pathinfo($name, PATHINFO_EXTENSION));
    if (!$isDirectory && ($name === 'index.php' || !in_array($extension, $extensions, true))) {
        continue;
    }

    $entries[] = ['name' => $name, 'directory' => $isDirectory];
}

usort($entries, static function (array $a, array $b): int {
    if ($a['directory'] !== $b['directory']) {
        return $a['directory'] ? -1 : 1;
    }
    return strnatcasecmp($a['name'], $b['name']);
});
?>
<!doctype html>
<html lang="en">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Audiobooks</title>
</head>
<body>
<ul>
    <?php foreach ($entries as $entry): ?>
        <?php
        $suffix = $entry['directory'] ? '/' : '';
        $href = rawurlencode($entry['name']) . $suffix;
        $label = $entry['name'] . $suffix;
        ?>
        <li><a href="<?= htmlspecialchars($href, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8') ?>"><?= htmlspecialchars($label, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8') ?></a></li>
    <?php endforeach; ?>
</ul>
</body>
</html>
