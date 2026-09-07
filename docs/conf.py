project = 'Expanse for ForceCommand'
version = '0.1.0'
release = '0.1.0-SNAPSHOT'
extensions = ['myst_parser']
myst_heading_anchors = 4
source_suffix = {
    '.md': 'markdown',
}
root_doc = 'index'
exclude_patterns = ['_build', 'requirements.txt', 'conf.py']
html_theme = 'furo'
html_theme_options = {
    'top_of_page_buttons': [],
}
html_title = 'Expanse for ForceCommand v' + version
html_static_path = ['_static']
html_css_files = ['custom.css']
html_show_sourcelink = False
html_copy_source = False
